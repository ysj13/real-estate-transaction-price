package com.realestate.transaction.register;

import com.realestate.transaction.register.AreaTypeSummary.AreaType;
import com.realestate.transaction.register.RegisterRows.UnitArea;
import jakarta.annotation.PreDestroy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 건축HUB 대용량 제공 파일(건축물대장 전유공용면적)에서 평형별 세대수와 공급면적을 읽어 building_area_type 에 넣는다.
 * <ul>
 *   <li>폴더에 exclusive-area.zip 이 있어야 한다. 풀면 수십 GB 라 풀지 않고 읽는다.</li>
 *   <li>단지의 대표 지번 PNU 와 대지 위치가 같은 줄만 쓴다. 같은 PNU 를 여러 단지가 쓰면 건너뛴다.</li>
 *   <li>파일이 대지 순서로 정렬되어 있지 않아, 대상 단지의 호별 면적을 메모리에 모두 모은 뒤 한꺼번에 넣는다
 *       (수도권 약 540만 호에 수백 MB).</li>
 *   <li>대장에서 찾은 단지는 원래 있던 평형 줄을 지우고 새로 넣는다. 여러 번 돌려도 결과가 같다.</li>
 *   <li>끝나면 단지 세대수를 평형별 세대수 합과 맞춘다 ({@link HouseholdReconciler}).</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AreaTypeLoader {

    static final String FILE = "exclusive-area.zip";
    private static final int BATCH_SIZE = 1000;
    private static final long LOG_EVERY_LINES = 10_000_000;

    private final JdbcTemplate jdbcTemplate;
    private final HouseholdReconciler householdReconciler;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "area-type-loader");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean stopRequested;
    private volatile Progress progress = new Progress(null, 0, 0, 0, 0, null);

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param step       지금 하는 일. 끝났으면 null
     * @param linesRead  지금까지 읽은 파일 줄 수
     * @param targets    대장에서 찾으려 한 단지 수
     * @param loaded     평형 정보를 넣은 단지 수
     * @param types      넣은 평형 줄 수
     * @param stopReason 멈춘 이유. 도는 중이면 null
     */
    public record Progress(String step, long linesRead, int targets, int loaded, int types, String stopReason) {
    }

    /**
     * @param directory 대장 파일이 있는 폴더
     * @return 새로 시작했으면 true, 이미 돌고 있으면 false
     * @throws IllegalArgumentException 폴더에 파일이 없을 때
     */
    public boolean start(Path directory) {
        if (!Files.isRegularFile(directory.resolve(FILE))) {
            throw new IllegalArgumentException("파일이 없습니다: " + directory.resolve(FILE));
        }
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        stopRequested = false;
        executor.submit(() -> {
            try {
                run(directory);
            } catch (RuntimeException | OutOfMemoryError e) {
                log.error("전유공용면적 적재가 예상하지 못한 오류로 멈췄습니다", e);
                Progress current = progress;
                progress = new Progress(null, current.linesRead(), current.targets(), current.loaded(), current.types(),
                        "예상하지 못한 오류: " + e.getClass().getSimpleName());
            } finally {
                running.set(false);
            }
        });
        return true;
    }

    public void requestStop() {
        stopRequested = true;
    }

    public boolean isRunning() {
        return running.get();
    }

    public Progress progress() {
        return progress;
    }

    void run(Path directory) {
        Map<String, Long> buildingByPnu = new HashMap<>();
        Map<String, Integer> usage = new HashMap<>();
        jdbcTemplate.query("select building_id, pnu from building_address where is_main and pnu is not null", rs -> {
            buildingByPnu.put(rs.getString("pnu"), rs.getLong("building_id"));
            usage.merge(rs.getString("pnu"), 1, Integer::sum);
        });
        buildingByPnu.keySet().removeIf(pnu -> usage.get(pnu) > 1);
        int targets = buildingByPnu.size();

        // 단지 → (동|호 → [전용면적 합, 주거공용면적 합])
        Map<Long, Map<String, double[]>> units = new HashMap<>();
        long[] lines = {0};
        progress = new Progress("전유공용면적 읽는 중", 0, targets, 0, 0, null);
        RegisterFileReader.readEach(directory.resolve(FILE), columns -> {
            if (++lines[0] % LOG_EVERY_LINES == 0) {
                progress = new Progress("전유공용면적 읽는 중", lines[0], targets, 0, 0, null);
                log.info("전유공용면적 읽는 중 {}줄", lines[0]);
            }
            // 대상이 아닌 줄이 대부분이라 PNU 부터 본다
            if (columns.length < 39) {
                return !stopRequested;
            }
            Long buildingId = buildingByPnu.get(RegisterRows.pnuOf(columns[8], columns[9], columns[10], columns[11], columns[12]));
            UnitArea row = buildingId == null ? null : UnitArea.parse(columns);
            if (row != null && row.counted()) {
                double[] unit = units.computeIfAbsent(buildingId, key -> new HashMap<>())
                        .computeIfAbsent(row.dongName() + "|" + row.hoName(), key -> new double[2]);
                unit[row.exclusive() ? 0 : 1] += row.area();
            }
            return !stopRequested;
        });
        if (stopRequested) {
            progress = new Progress(null, lines[0], targets, 0, 0, "중지 요청으로 멈춤 (넣은 것 없음)");
            return;
        }

        progress = new Progress("평형 정보를 넣는 중", lines[0], targets, 0, 0, null);
        List<Object[]> deletes = new ArrayList<>();
        List<Object[]> inserts = new ArrayList<>();
        int loaded = 0;
        int typeCount = 0;
        for (Map.Entry<Long, Map<String, double[]>> entry : units.entrySet()) {
            List<AreaType> types = AreaTypeSummary.of(entry.getValue().values());
            if (types.isEmpty()) {
                continue;
            }
            deletes.add(new Object[] {entry.getKey()});
            for (AreaType type : types) {
                inserts.add(new Object[] {entry.getKey(), type.exclusiveArea(), type.supplyArea(), type.householdCount()});
            }
            loaded++;
            typeCount += types.size();
            if (inserts.size() >= BATCH_SIZE) {
                save(deletes, inserts);
                progress = new Progress("평형 정보를 넣는 중", lines[0], targets, loaded, typeCount, null);
            }
        }
        save(deletes, inserts);
        householdReconciler.reconcile();
        progress = new Progress(null, lines[0], targets, loaded, typeCount, "끝까지 처리함");
        log.info("전유공용면적 적재 끝: 대상 {}, 넣은 단지 {}, 평형 {}줄", targets, loaded, typeCount);
    }

    private void save(List<Object[]> deletes, List<Object[]> inserts) {
        if (deletes.isEmpty()) {
            return;
        }
        jdbcTemplate.batchUpdate("delete from building_area_type where building_id = ?", deletes);
        jdbcTemplate.batchUpdate("""
                insert into building_area_type (building_id, exclusive_area, supply_area, household_count)
                values (?, ?, ?, ?)
                """, inserts);
        deletes.clear();
        inserts.clear();
    }

    @PreDestroy
    void shutdown() {
        stopRequested = true;
        executor.shutdownNow();
    }
}
