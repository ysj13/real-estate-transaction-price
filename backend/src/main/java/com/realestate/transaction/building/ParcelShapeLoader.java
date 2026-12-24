package com.realestate.transaction.building;

import com.realestate.transaction.jdbc.CopyRows;
import com.realestate.transaction.job.SingleRun;
import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 브이월드 연속지적도형정보 파일(AL_D002_시도_날짜.zip)로 건물의 좌표와 경계를 채운다.
 * <ul>
 *   <li>건물의 필지(building_parcel)에 있는 필지의 도형만 읽는다. 좌표는 EPSG:5186 미터에서 경위도로 바꾼다.</li>
 *   <li>경계(building.boundary)는 건물에 속한 필지의 도형을 합친 것이다. 맞닿은 필지 사이의 선은 사라진다.</li>
 *   <li>좌표(building.latitude, longitude)는 그 합친 도형의 중심이다.</li>
 *   <li>같은 필지가 파일에 여러 번 나오면 그 도형들을 합쳐 한 필지로 본다.</li>
 *   <li>모든 필지가 이번에 읽은 시도(읽은 레코드의 필지 번호 앞 2자리)에 속한 건물만 고친다.
 *       그 건물의 좌표와 경계를 먼저 비우고 채우므로, 파일에서 도형이 사라진 건물은 좌표와 경계가 빈다.
 *       필지가 여러 시도에 걸친 건물은 그 시도의 파일이 모두 폴더에 있을 때만 고친다.</li>
 * </ul>
 * 한 트랜잭션이라 도중에 멈추면 아무것도 바뀌지 않고, 여러 번 돌려도 결과가 같다.
 * 건물을 다시 적재해 필지가 바뀌었으면 ({@link BuildingLoader}) 이것도 다시 돌려야 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ParcelShapeLoader {

    static final String FILE_PATTERN = "AL_D002_*.zip";

    private static final long LOG_EVERY_RECORDS = 500_000;
    private static final int FETCH_SIZE = 1_000;
    private static final int BATCH_SIZE = 500;

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    private final SingleRun job = new SingleRun("parcel-shape-loader");
    private volatile Progress progress = new Progress(null, 0, 0, 0, 0, null);

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param step             지금 하는 일. 끝났으면 null
     * @param recordsRead      연속지적도 파일에서 읽은 레코드 수
     * @param matchedParcels   건물의 필지와 맞아 도형을 얻은 필지 수
     * @param filledBuildings  좌표와 경계를 채운 건물 수
     * @param discardedParcels 쓸 수 없는 도형(점이 모자라거나 빈 도형)이라 버린 필지 수
     * @param stopReason       멈춘 이유. 도는 중이면 null
     */
    public record Progress(String step, long recordsRead, int matchedParcels, int filledBuildings,
                           int discardedParcels, String stopReason) {
    }

    /** 파일들을 읽으며 모으는 것. */
    private static final class Reading {
        /** 읽은 레코드 수 */
        private long records;
        /** 쓸 수 없는 도형이라 버린 필지 수 */
        private int discardedParcels;
        /** 읽은 레코드의 시도 코드(필지 번호 앞 2자리) */
        private final Set<String> sidoCodes = new HashSet<>();
    }

    /**
     * @param directory 연속지적도형정보 파일(AL_D002_*.zip)이 있는 폴더
     * @return 새로 시작했으면 true, 이미 돌고 있으면 false
     * @throws IllegalArgumentException 폴더에 파일이 하나도 없을 때
     */
    public boolean start(Path directory) {
        SourceFiles.find(directory, FILE_PATTERN);
        return job.start(() -> {
            try {
                run(directory);
            } catch (RuntimeException e) {
                log.error("건물 좌표·경계 적재가 예상하지 못한 오류로 멈췄습니다", e);
                progress = new Progress(null, progress.recordsRead(), 0, 0, 0,
                        "예상하지 못한 오류: " + e.getClass().getSimpleName() + " (바뀐 것 없음)");
            }
        });
    }

    /** 파일을 읽는 동안에만 멈춘다. 읽기가 끝나 건물을 고치기 시작하면 끝까지 한다. */
    public void requestStop() {
        job.requestStop();
    }

    public boolean isRunning() {
        return job.isRunning();
    }

    public Progress progress() {
        return progress;
    }

    /** 한 트랜잭션으로 묶고, 중지 요청으로 멈췄으면 되돌린다. 테스트처럼 바깥에서 트랜잭션을 잡고 있으면 거기에 합류한다. */
    void run(Path directory) {
        List<Path> files = SourceFiles.find(directory, FILE_PATTERN);
        transactionTemplate.executeWithoutResult(status -> {
            if (!load(files)) {
                status.setRollbackOnly();
            }
        });
    }

    /** @return 끝까지 했으면 true, 중지 요청으로 멈췄으면 false */
    private boolean load(List<Path> files) {
        createStaging();

        report("건물의 필지를 읽는 중", 0, 0, 0);
        Set<String> parcels = buildingParcels();
        Reading reading = new Reading();
        for (Path file : files) {
            copy(file, parcels, reading);
            if (job.stopRequested()) {
                progress = new Progress(null, reading.records, 0, 0, 0, "중지 요청으로 멈춤 (바뀐 것 없음)");
                return false;
            }
        }

        report("여러 번 나온 필지를 합치는 중", reading.records, 0, reading.discardedParcels);
        int discarded = reading.discardedParcels + mergeDuplicates();
        jdbcTemplate.execute("create index on stage_parcel_shape (pnu)");
        jdbcTemplate.execute("analyze stage_parcel_shape");
        int matched = jdbcTemplate.queryForObject("select count(*) from stage_parcel_shape", Integer.class);

        report("고칠 건물의 좌표와 경계를 비우는 중", reading.records, matched, discarded);
        clearTargetBuildings(reading.sidoCodes);

        report("건물에 좌표와 경계를 넣는 중", reading.records, matched, discarded);
        int filled = fillSingleParcelBuildings() + fillMultiParcelBuildings();

        progress = new Progress(null, reading.records, matched, filled, discarded, "끝까지 처리함");
        log.info("건물 좌표·경계 적재 끝: 읽은 레코드 {}, 맞은 필지 {}, 좌표와 경계를 채운 건물 {}, 버린 필지 {}",
                reading.records, matched, filled, discarded);
        return true;
    }

    private void report(String step, long recordsRead, int matchedParcels, int discardedParcels) {
        progress = new Progress(step, recordsRead, matchedParcels, 0, discardedParcels, null);
    }

    private void createStaging() {
        // 임시 테이블은 커밋할 때 없어지지만, 바깥 트랜잭션 안에서 두 번 돌면 앞의 것이 남아 있다
        jdbcTemplate.execute("drop table if exists stage_parcel_shape");
        jdbcTemplate.execute("""
                create temp table stage_parcel_shape (
                    pnu varchar(19), latitude numeric(9, 6), longitude numeric(9, 6), boundary text) on commit drop
                """);
    }

    /** 건물의 필지 번호 전체. 파일에서 이 필지의 도형만 고른다. */
    private Set<String> buildingParcels() {
        Set<String> parcels = new HashSet<>();
        jdbcTemplate.query(connection -> {
            PreparedStatement select = connection.prepareStatement("select distinct pnu from building_parcel");
            select.setFetchSize(10_000);
            return select;
        }, rows -> {
            parcels.add(rows.getString(1));
        });
        return parcels;
    }

    /**
     * 파일 하나에서 건물의 필지인 레코드만 경위도 도형으로 바꿔 임시 테이블에 흘려 넣는다.
     *
     * @param reading 이 파일에서 읽은 레코드 수, 버린 필지 수, 읽은 시도를 여기에 더한다
     */
    private void copy(Path file, Set<String> parcels, Reading reading) {
        String step = file.getFileName() + " 읽는 중";
        report(step, reading.records, 0, reading.discardedParcels);
        reading.records += jdbcTemplate.execute((ConnectionCallback<Long>) connection -> {
            try (CopyRows rows = new CopyRows(connection, "stage_parcel_shape", "pnu, latitude, longitude, boundary")) {
                long[] count = {0};
                long records = ParcelShapeFileReader.readEach(file, (pnu, rings) -> {
                    if (++count[0] % LOG_EVERY_RECORDS == 0) {
                        report(step, reading.records + count[0], 0, reading.discardedParcels);
                        log.info("{} {}개", step, count[0]);
                    }
                    // 필지 번호가 빈 레코드는 어느 시도인지 알 수 없다
                    if (pnu.length() >= 2) {
                        reading.sidoCodes.add(pnu.substring(0, 2));
                    }
                    if (parcels.contains(pnu)) {
                        ParcelShape shape = ParcelShape.ofRings(rings);
                        if (shape == null) {
                            reading.discardedParcels++;
                        } else {
                            rows.row(pnu, shape.latitude().toPlainString(), shape.longitude().toPlainString(),
                                    shape.boundary());
                        }
                    }
                    return !job.stopRequested();
                });
                rows.finish();
                log.info("{} 끝: 읽은 레코드 {}, 고른 필지 {}", step, records, rows.rows());
                return records;
            }
        });
    }

    /**
     * 같은 필지가 여러 레코드로 나온 것을 한 줄로 합친다. 파일 안에서 붙어 나오지 않을 수 있어서 다 넣은 뒤에 고른다.
     *
     * @return 합친 도형을 쓸 수 없어서 버린 필지 수
     */
    private int mergeDuplicates() {
        Map<String, List<String>> duplicates = new LinkedHashMap<>();
        jdbcTemplate.query("""
                select pnu, boundary from stage_parcel_shape
                where pnu in (select pnu from stage_parcel_shape group by pnu having count(*) > 1)
                """, rows -> {
            duplicates.computeIfAbsent(rows.getString(1), pnu -> new ArrayList<>()).add(rows.getString(2));
        });
        if (duplicates.isEmpty()) {
            return 0;
        }
        jdbcTemplate.update("delete from stage_parcel_shape where pnu = any(?)",
                ps -> ps.setArray(1, ps.getConnection().createArrayOf("varchar", duplicates.keySet().toArray())));
        int discarded = jdbcTemplate.execute((ConnectionCallback<Integer>) connection -> {
            int unusable = 0;
            try (CopyRows rows = new CopyRows(connection, "stage_parcel_shape", "pnu, latitude, longitude, boundary")) {
                for (Map.Entry<String, List<String>> duplicate : duplicates.entrySet()) {
                    ParcelShape shape = ParcelShape.ofBoundaries(duplicate.getValue());
                    if (shape == null) {
                        unusable++;
                    } else {
                        rows.row(duplicate.getKey(), shape.latitude().toPlainString(),
                                shape.longitude().toPlainString(), shape.boundary());
                    }
                }
                rows.finish();
            }
            return unusable;
        });
        log.info("여러 번 나온 필지 {}개를 합쳤습니다", duplicates.size());
        return discarded;
    }

    /**
     * 모든 필지가 이번에 읽은 시도에 속한 건물을 stage_target_building 에 고르고, 그 건물의 좌표와 경계를 비운다.
     * 필지가 읽지 않은 시도에도 있는 건물은 도형을 다 알 수 없으므로 고르지 않는다.
     *
     * @param sidoCodes 읽은 레코드의 시도 코드
     */
    private void clearTargetBuildings(Set<String> sidoCodes) {
        jdbcTemplate.execute("drop table if exists stage_target_building");
        jdbcTemplate.update("""
                create temp table stage_target_building on commit drop as
                select building_id
                from building_parcel
                group by building_id
                having bool_and(left(pnu, 2) = any(?))
                """, ps -> ps.setArray(1, ps.getConnection().createArrayOf("varchar", sidoCodes.toArray())));
        jdbcTemplate.execute("analyze stage_target_building");
        jdbcTemplate.update("""
                update building b set latitude = null, longitude = null, boundary = null
                from stage_target_building t
                where t.building_id = b.id
                """);
    }

    /**
     * 도형이 있는 필지가 하나뿐인 건물은 그 필지의 도형이 곧 합친 도형이라 좌표와 경계를 그대로 옮긴다.
     *
     * @return 좌표와 경계를 넣은 건물 수
     */
    private int fillSingleParcelBuildings() {
        return jdbcTemplate.update("""
                update building b
                set latitude = s.latitude, longitude = s.longitude, boundary = cast(s.boundary as jsonb)
                from (
                    select p.building_id, min(s.latitude) as latitude, min(s.longitude) as longitude,
                           min(s.boundary) as boundary
                    from stage_target_building t
                    join building_parcel p on p.building_id = t.building_id
                    join stage_parcel_shape s on s.pnu = p.pnu
                    group by p.building_id
                    having count(*) = 1
                ) s
                where s.building_id = b.id
                """);
    }

    /**
     * 도형이 있는 필지가 둘 이상인 건물은 필지의 도형을 합쳐 좌표와 경계를 만든다. 건물 하나가 한 줄이고, 수만 개라서 흘려 읽는다.
     *
     * @return 좌표와 경계를 넣은 건물 수
     */
    private int fillMultiParcelBuildings() {
        return jdbcTemplate.execute((ConnectionCallback<Integer>) connection -> {
            int buildings = 0;
            try (PreparedStatement select = connection.prepareStatement("""
                         select p.building_id, array_agg(s.boundary)
                         from stage_target_building t
                         join building_parcel p on p.building_id = t.building_id
                         join stage_parcel_shape s on s.pnu = p.pnu
                         group by p.building_id
                         having count(*) > 1
                         """);
                 PreparedStatement update = connection.prepareStatement(
                         "update building set latitude = ?, longitude = ?, boundary = cast(? as jsonb) where id = ?")) {
                select.setFetchSize(FETCH_SIZE);
                try (ResultSet rows = select.executeQuery()) {
                    while (rows.next()) {
                        String[] boundaries = (String[]) rows.getArray(2).getArray();
                        ParcelShape shape = ParcelShape.ofBoundaries(Arrays.asList(boundaries));
                        if (shape != null) {
                            update.setBigDecimal(1, shape.latitude());
                            update.setBigDecimal(2, shape.longitude());
                            update.setString(3, shape.boundary());
                            update.setLong(4, rows.getLong(1));
                            update.addBatch();
                            if (++buildings % BATCH_SIZE == 0) {
                                update.executeBatch();
                            }
                        }
                    }
                }
                update.executeBatch();
            }
            return buildings;
        });
    }

    @PreDestroy
    void shutdown() {
        job.shutdown();
    }
}
