package com.realestate.transaction.building;

import com.realestate.transaction.building.ComplexParcelGroups.Member;
import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.job.SingleRun;
import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 건축물대장 원본(register_*)으로 건물(building), 건물의 필지(building_parcel), 평형(building_area_type)을 만든다.
 * <ul>
 *   <li>건물 한 줄은 필지 + 주거 형태다. 대장 전유부에 그 주거 형태의 호가 있는 필지마다 한 줄이 생기고,
 *       한 필지에 아파트와 오피스텔이 같이 있으면 건물이 둘이다.</li>
 *   <li>같은 공동주택코드를 가진 필지는 한 건물이다. 이 묶음은 폴더의 브이월드 공동주택가격정보 파일
 *       (AL_D167_시도_날짜.zip)에서 읽는다. 파일은 묶는 데만 쓰고 테이블에 넣지 않는다.</li>
 *   <li>대표 필지(building.pnu)는 건물의 필지 가운데 호가 가장 많은 필지다. 호 수가 같으면 필지 번호가 작은 쪽이다.</li>
 *   <li>건물 번호는 주거 형태와 대표 필지가 같으면 다시 적재해도 그대로다. 값만 고친다.
 *       대장에서 사라진 건물은 지운다. 그 건물에 붙어 있던 거래는 건물이 비고, 필지와 평형은 같이 지워진다.</li>
 *   <li>헐린 건물(closed_building)도 여기서 만든다. 폐쇄말소대장에서 온 말소된 호가 있는 필지 + 주거 형태마다 한 줄이고,
 *       building 과는 따로 둔다. 헐리기 전의 거래가 붙을 곳이라 필지, 주거 형태, 말소일, 평형의 전용면적만 갖는다.</li>
 *   <li>평형 번호도 건물과 전용면적이 같으면 다시 적재해도 그대로다. 값만 고친다.
 *       대장에서 사라진 평형은 지운다. 그 평형에 붙어 있던 거래는 평형이 빈다.</li>
 * </ul>
 * 여기에는 실행과 순서만 있다. SQL 과 칸마다 값을 가져오는 곳은 {@link BuildingStore} 에 있다.
 * <p>
 * 적재할 시군구의 건물을 한 트랜잭션에서 고치므로 도중에 멈추면 아무것도 바뀌지 않고, 여러 번 돌려도 결과가 같다.
 * 좌표와 경계는 여기서 채우지 않는다 ({@link ParcelShapeLoader}).
 * 다시 적재한 뒤에는 거래를 다시 반영해야 새 필지와 새 평형에 거래가 붙는다 (POST /api/admin/collection/reapply).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BuildingLoader {

    static final String FILE_PATTERN = "AL_D167_*.zip";

    /** 공동주택가격정보의 공동주택구분명이 뜻하는 주거 형태. 여기에 없는 값의 줄은 건너뛴다 */
    private static final Map<String, HousingType> COMPLEX_TYPES = Map.of(
            "아파트", HousingType.APT,
            "다세대", HousingType.ROW,
            "빌라", HousingType.ROW);
    private static final long LOG_EVERY_LINES = 1_000_000;

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final BuildingStore store;

    private final SingleRun job = new SingleRun("building-loader");
    private volatile Progress progress = new Progress(null, 0, 0, 0, 0, 0, 0, null);

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param step                          지금 하는 일. 끝났으면 null
     * @param linesRead                     공동주택가격정보 파일에서 읽은 줄 수
     * @param groupedParcels                같은 공동주택코드라서 다른 필지의 건물로 묶인 필지 수
     * @param buildings                     넣거나 고친 건물 수
     * @param parcels                       넣은 건물의 필지 수 (부속지번 포함)
     * @param areaTypes                     넣거나 고친 평형 수
     * @param buildingsWithoutLegalDongName 필지의 법정동이 법정동(legal_dong)에 없어 만들지 못한 건물 수
     * @param stopReason                    멈춘 이유. 도는 중이면 null
     */
    public record Progress(String step, long linesRead, int groupedParcels, int buildings, int parcels, int areaTypes,
                           int buildingsWithoutLegalDongName, String stopReason) {
    }

    /**
     * 수집 대상 시군구(collection_target) 전체의 건물을 뒤에서 다시 만든다.
     *
     * @param directory 공동주택가격정보 파일(AL_D167_*.zip)이 있는 폴더
     * @return 새로 시작했으면 true, 이미 돌고 있으면 false
     * @throws IllegalArgumentException 폴더에 파일이 하나도 없을 때
     */
    public boolean start(Path directory) {
        SourceFiles.find(directory, FILE_PATTERN);
        return job.start(() -> {
            try {
                run(directory, new HashSet<>(
                        jdbcTemplate.queryForList("select sigungu_code from collection_target", String.class)));
            } catch (RuntimeException e) {
                log.error("건물 적재가 예상하지 못한 오류로 멈췄습니다", e);
                progress = new Progress(null, progress.linesRead(), 0, 0, 0, 0, 0,
                        "예상하지 못한 오류: " + e.getClass().getSimpleName() + " (바뀐 것 없음)");
            }
        });
    }

    /** 파일을 읽는 동안에만 멈춘다. 읽기가 끝나 테이블을 고치기 시작하면 끝까지 한다. */
    public void requestStop() {
        job.requestStop();
    }

    public boolean isRunning() {
        return job.isRunning();
    }

    public Progress progress() {
        return progress;
    }

    /**
     * 한 트랜잭션으로 건물을 다시 만든다. 중지 요청으로 멈추면 되돌린다.
     * 운영에서는 항상 적재 대상 시군구 전체를 넘긴다. 일부만 넘기는 것은 테스트용이다.
     *
     * @param sigunguCodes 적재할 시군구. 이 시군구의 건물을 대장에 맞춰 넣고 고치고 지운다
     */
    void run(Path directory, Set<String> sigunguCodes) {
        List<Path> files = SourceFiles.find(directory, FILE_PATTERN);
        String[] codes = sigunguCodes.toArray(String[]::new);
        boolean finished = Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            boolean done = load(files, codes);
            if (!done) {
                status.setRollbackOnly();
            }
            return done;
        }));
        // 통계는 적재가 커밋된 뒤에 잡는다. 테스트처럼 바깥 트랜잭션 안에서 돌았으면 아직 커밋되지 않았으므로 잡지 않는다
        if (finished && !TransactionSynchronizationManager.isActualTransactionActive()) {
            store.analyze();
        }
    }

    /** @return 끝까지 했으면 true, 중지 요청으로 멈췄으면 false */
    private boolean load(List<Path> files, String[] sigunguCodes) {
        store.dropStaging();

        report("대장에서 호가 있는 필지를 읽는 중", 0, 0);
        store.stageUnits(sigunguCodes);
        ComplexParcelGroups groups = new ComplexParcelGroups(store.findTargetParcels());
        long lines = 0;
        for (Path file : files) {
            lines += group(file, groups, lines);
            if (job.stopRequested()) {
                progress = new Progress(null, lines, 0, 0, 0, 0, 0, "중지 요청으로 멈춤 (바뀐 것 없음)");
                return false;
            }
        }
        List<Member> members = groups.members();

        report("건물을 만드는 중", lines, members.size());
        int stagedBuildings = store.stage(members);

        report("테이블에 넣는 중", lines, members.size());
        int buildings = store.upsertBuildings();
        int deletedBuildings = store.deleteMissingBuildings(sigunguCodes);
        int parcels = store.replaceParcels(sigunguCodes);
        int areaTypes = store.upsertAreaTypes(sigunguCodes);
        int closedBuildings = store.replaceClosedBuildings(sigunguCodes);

        progress = new Progress(null, lines, members.size(), buildings, parcels, areaTypes,
                stagedBuildings - buildings, "끝까지 처리함");
        log.info("건물 적재 끝: 넣거나 고친 건물 {}, 지운 건물 {}, 필지 {}, 평형 {}, 헐린 건물 {}, 법정동 이름을 찾지 못해 만들지 못한 건물 {}",
                buildings, deletedBuildings, parcels, areaTypes, closedBuildings, stagedBuildings - buildings);
        return true;
    }

    /**
     * 공동주택가격정보 파일 하나를 읽어 같은 공동주택코드의 필지를 묶는다.
     *
     * @param linesBefore 앞 파일들에서 읽은 줄 수. 진행 상황에 더해 보여 준다
     * @return 이 파일에서 읽은 줄 수
     */
    private long group(Path file, ComplexParcelGroups groups, long linesBefore) {
        String step = file.getFileName() + " 읽는 중";
        report(step, linesBefore, 0);
        long[] count = {0};
        long[] withoutKey = {0};
        long[] otherType = {0};
        long[] notTarget = {0};
        long lines = ComplexPriceFileReader.readEach(file, row -> {
            if (++count[0] % LOG_EVERY_LINES == 0) {
                report(step, linesBefore + count[0], 0);
                log.info("{} {}줄", step, count[0]);
            }
            HousingType housingType = COMPLEX_TYPES.get(row.complexTypeName());
            if (row.pnu().isEmpty() || row.complexCode().isEmpty()) {
                withoutKey[0]++;
            } else if (housingType == null) {
                otherType[0]++;
            } else if (!groups.add(row.complexCode(), housingType, row.pnu())) {
                notTarget[0]++;
            }
            return !job.stopRequested();
        });
        log.info("{} 끝: 읽은 줄 {}, 필지 번호나 공동주택코드가 없는 줄 {}, 모르는 공동주택구분명인 줄 {}, 대장에 그 주거 형태의 호가 없는 필지의 줄 {}",
                step, lines, withoutKey[0], otherType[0], notTarget[0]);
        return lines;
    }

    /** 도는 중의 진행 상황을 바꾼다. 건물·필지·평형 수는 끝나야 정해지므로 0 으로 둔다. */
    private void report(String step, long linesRead, int groupedParcels) {
        progress = new Progress(step, linesRead, groupedParcels, 0, 0, 0, 0, null);
    }

    @PreDestroy
    void shutdown() {
        job.shutdown();
    }
}
