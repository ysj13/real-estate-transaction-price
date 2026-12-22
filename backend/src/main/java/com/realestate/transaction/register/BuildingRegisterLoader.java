package com.realestate.transaction.register;

import com.realestate.transaction.job.SingleRun;
import com.realestate.transaction.register.RegisterRows.Recap;
import com.realestate.transaction.register.RegisterRows.Title;
import com.realestate.transaction.service.BuildingInfoResolver;
import jakarta.annotation.PreDestroy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 건축HUB 대용량 제공 파일(건축물대장)에서 단지 기본정보를 읽어 building_register 에 넣는다.
 * <ul>
 *   <li>폴더에 총괄표제부(recap-title.zip)와 표제부(title.zip)가 있어야 한다. 전국 파일을 그대로 두면 된다.</li>
 *   <li>단지의 대표 지번 PNU(building_address.is_main)와 대장의 대지 위치가 같은 줄만 쓴다.</li>
 *   <li>필지를 단지 하나가 쓰면 그 필지의 대장 값을 모아 넣는다 ({@link RegisterSummary}).</li>
 *   <li>필지를 여러 단지가 같이 쓰면 대장 값이 어느 단지 것인지 가릴 수 없다.
 *       동별 세대수가 거래된 동으로 정확히 나눠질 때만 세대수 하나를 넣는다 ({@link DongSplit}).</li>
 *   <li>building_register 를 통째로 새로 채우므로 여러 번 돌려도 결과가 같다. 새 달 파일이 나오면 폴더만 바꿔 다시 돌리면 된다.</li>
 *   <li>building 은 직접 고치지 않는다. 끝나면 {@link BuildingInfoResolver} 가 다시 계산한다.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BuildingRegisterLoader {

    static final String RECAP_FILE = "recap-title.zip";
    static final String TITLE_FILE = "title.zip";
    private static final long LOG_EVERY_LINES = 2_000_000;

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final BuildingInfoResolver buildingInfoResolver;

    private final SingleRun job = new SingleRun("register-loader");
    private volatile Progress progress = new Progress(null, 0, 0, 0, 0, 0, null);

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param step        지금 하는 일. 끝났으면 null
     * @param linesRead   지금까지 읽은 파일 줄 수 (두 파일 합)
     * @param targets     대표 지번 PNU 가 있는 단지 수
     * @param sharedPnu   그중 PNU 가 다른 단지와 겹치는 단지 수
     * @param updated     대장 값을 넣은 단지 수
     * @param notFound    대장에서 못 찾았거나 넣을 값이 없던 단지 수
     * @param stopReason  멈춘 이유. 도는 중이면 null
     */
    public record Progress(String step, long linesRead, int targets, int sharedPnu, int updated, int notFound,
                           String stopReason) {
    }

    /**
     * @param directory 대장 파일이 있는 폴더
     * @return 새로 시작했으면 true, 이미 돌고 있으면 false
     * @throws IllegalArgumentException 폴더에 파일이 없을 때
     */
    public boolean start(Path directory) {
        for (String name : List.of(RECAP_FILE, TITLE_FILE)) {
            if (!Files.isRegularFile(directory.resolve(name))) {
                throw new IllegalArgumentException("파일이 없습니다: " + directory.resolve(name));
            }
        }
        return job.start(() -> {
            try {
                run(directory);
            } catch (RuntimeException e) {
                log.error("건축물대장 적재가 예상하지 못한 오류로 멈췄습니다", e);
                Progress current = progress;
                progress = new Progress(null, current.linesRead(), current.targets(), current.sharedPnu(),
                        current.updated(), current.notFound(), "예상하지 못한 오류: " + e.getClass().getSimpleName());
            }
        });
    }

    public void requestStop() {
        job.requestStop();
    }

    public boolean isRunning() {
        return job.isRunning();
    }

    public Progress progress() {
        return progress;
    }

    void run(Path directory) {
        Map<String, List<Long>> buildingsByPnu = MainParcels.buildingsByPnu(jdbcTemplate);
        int targets = buildingsByPnu.values().stream().mapToInt(List::size).sum();
        int shared = buildingsByPnu.values().stream().filter(ids -> ids.size() > 1).mapToInt(List::size).sum();

        Map<String, List<Recap>> recaps = new HashMap<>();
        Map<String, List<Title>> titles = new HashMap<>();
        long[] lines = {0};

        progress = new Progress("총괄표제부 읽는 중", 0, targets, shared, 0, 0, null);
        RegisterFileReader.readEach(directory.resolve(RECAP_FILE), columns -> {
            Recap row = RegisterRows.Recap.parse(columns);
            if (row != null && buildingsByPnu.containsKey(row.pnu())) {
                recaps.computeIfAbsent(row.pnu(), key -> new ArrayList<>()).add(row);
            }
            return tick(lines, "총괄표제부 읽는 중", targets, shared);
        });
        if (!job.stopRequested()) {
            RegisterFileReader.readEach(directory.resolve(TITLE_FILE), columns -> {
                Title row = RegisterRows.Title.parse(columns);
                if (row != null && buildingsByPnu.containsKey(row.pnu())) {
                    titles.computeIfAbsent(row.pnu(), key -> new ArrayList<>()).add(row);
                }
                return tick(lines, "표제부 읽는 중", targets, shared);
            });
        }
        if (job.stopRequested()) {
            progress = new Progress(null, lines[0], targets, shared, 0, 0, "중지 요청으로 멈춤 (넣은 것 없음)");
            return;
        }

        progress = new Progress("단지에 넣는 중", lines[0], targets, shared, 0, 0, null);
        Map<Long, Set<String>> tradedDongs = tradedDongsOf(buildingsByPnu.values().stream()
                .filter(ids -> ids.size() > 1).flatMap(List::stream).toList());
        List<Object[]> rows = new ArrayList<>();
        buildingsByPnu.forEach((pnu, ids) -> {
            List<Title> parcelTitles = titles.getOrDefault(pnu, List.of());
            if (ids.size() == 1) {
                RegisterSummary summary = RegisterSummary.of(recaps.getOrDefault(pnu, List.of()), parcelTitles);
                if (!summary.isEmpty()) {
                    rows.add(row(ids.getFirst(), summary));
                }
                return;
            }
            Map<Long, Set<String>> dongs = new HashMap<>();
            ids.forEach(id -> dongs.put(id, tradedDongs.getOrDefault(id, Set.of())));
            DongSplit.split(parcelTitles, dongs).forEach((id, households) ->
                    rows.add(new Object[] {id, households, true, null, null, null, null, null}));
        });

        transactionTemplate.executeWithoutResult(status -> {
            jdbcTemplate.update("delete from building_register");
            jdbcTemplate.batchUpdate("""
                    insert into building_register (building_id, household_count, is_split_by_dong, dong_count, parking_count,
                                                   approved_date, floor_area_ratio, building_coverage_ratio)
                    values (?, ?, ?, ?, ?, ?, ?, ?)
                    """, rows);
            buildingInfoResolver.resolve();
        });
        progress = new Progress(null, lines[0], targets, shared, rows.size(), targets - rows.size(), "끝까지 처리함");
        log.info("건축물대장 적재 끝: 대상 {}, 넣음 {}, 못 찾음 {}, 그중 PNU 겹치는 단지 {}", targets, rows.size(),
                targets - rows.size(), shared);
    }

    /** @return 단지 → 거래에 적힌 동 이름({@link DongSplit#normalize} 한 것) */
    private Map<Long, Set<String>> tradedDongsOf(List<Long> buildingIds) {
        Map<Long, Set<String>> result = new HashMap<>();
        if (buildingIds.isEmpty()) {
            return result;
        }
        jdbcTemplate.query("""
                select distinct building_id, dong from sale_transaction
                where building_id = any(?) and dong is not null and trim(dong) <> ''
                """, ps -> ps.setArray(1, ps.getConnection().createArrayOf("bigint", buildingIds.toArray())), rs -> {
            result.computeIfAbsent(rs.getLong("building_id"), key -> new HashSet<>())
                    .add(DongSplit.normalize(rs.getString("dong")));
        });
        return result;
    }

    private static Object[] row(long buildingId, RegisterSummary summary) {
        return new Object[] {
                buildingId, summary.householdCount(), false, summary.dongCount(), summary.parkingCount(),
                summary.approvedDate() == null ? null : Date.valueOf(summary.approvedDate()),
                summary.floorAreaRatio(), summary.coverageRatio()};
    }

    /** 읽은 줄 수를 올리고 가끔 진행 상황을 고친다. 중지 요청이 있으면 false. */
    private boolean tick(long[] lines, String step, int targets, int shared) {
        if (++lines[0] % LOG_EVERY_LINES == 0) {
            progress = new Progress(step, lines[0], targets, shared, 0, 0, null);
            log.info("건축물대장 {} {}줄", step, lines[0]);
        }
        return !job.stopRequested();
    }

    @PreDestroy
    void shutdown() {
        job.shutdown();
    }
}
