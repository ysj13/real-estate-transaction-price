package com.realestate.transaction.register;

import com.realestate.transaction.register.RegisterRows.Recap;
import com.realestate.transaction.register.RegisterRows.Title;
import jakarta.annotation.PreDestroy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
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
 * 건축HUB 대용량 제공 파일(건축물대장)에서 단지 기본정보를 읽어 building 에 넣는다.
 * <ul>
 *   <li>폴더에 총괄표제부(recap-title.zip)와 표제부(title.zip)가 있어야 한다. 전국 파일을 그대로 두면 된다.</li>
 *   <li>단지의 대표 지번 PNU(building_address.is_main)와 대장의 대지 위치가 같은 줄만 쓴다.</li>
 *   <li>대장에 값이 있는 항목만 덮어쓴다. 대장에 없는 항목은 원래 값을 그대로 둔다.</li>
 *   <li>같은 PNU 를 여러 단지가 쓰면 대장 값이 어느 단지 것인지 가릴 수 없어서 건너뛴다.</li>
 *   <li>여러 번 돌려도 결과가 같다. 새 달 파일이 나오면 폴더만 바꿔 다시 돌리면 된다.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BuildingRegisterLoader {

    static final String RECAP_FILE = "recap-title.zip";
    static final String TITLE_FILE = "title.zip";
    private static final int BATCH_SIZE = 500;
    private static final long LOG_EVERY_LINES = 2_000_000;

    private final JdbcTemplate jdbcTemplate;
    private final HouseholdReconciler householdReconciler;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "register-loader");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean stopRequested;
    private volatile Progress progress = new Progress(null, 0, 0, 0, 0, 0, null);

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param step        지금 하는 일. 끝났으면 null
     * @param linesRead   지금까지 읽은 파일 줄 수 (두 파일 합)
     * @param targets     대장에서 찾으려 한 단지 수 (PNU 가 있고 다른 단지와 겹치지 않는 단지)
     * @param sharedPnu   PNU 가 다른 단지와 겹쳐 건너뛴 단지 수
     * @param updated     기본정보를 넣은 단지 수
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
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        stopRequested = false;
        executor.submit(() -> {
            try {
                run(directory);
            } catch (RuntimeException e) {
                log.error("건축물대장 적재가 예상하지 못한 오류로 멈췄습니다", e);
                Progress current = progress;
                progress = new Progress(null, current.linesRead(), current.targets(), current.sharedPnu(),
                        current.updated(), current.notFound(), "예상하지 못한 오류: " + e.getClass().getSimpleName());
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
        // PNU → 단지. 같은 PNU 를 두 단지 이상이 쓰면 뺀다
        Map<String, Long> buildingByPnu = new HashMap<>();
        Map<String, Integer> usage = new HashMap<>();
        jdbcTemplate.query("select building_id, pnu from building_address where is_main and pnu is not null", rs -> {
            buildingByPnu.put(rs.getString("pnu"), rs.getLong("building_id"));
            usage.merge(rs.getString("pnu"), 1, Integer::sum);
        });
        int shared = usage.values().stream().filter(count -> count > 1).mapToInt(Integer::intValue).sum();
        buildingByPnu.keySet().removeIf(pnu -> usage.get(pnu) > 1);
        int targets = buildingByPnu.size();

        Map<String, List<Recap>> recaps = new HashMap<>();
        Map<String, List<Title>> titles = new HashMap<>();
        long[] lines = {0};

        progress = new Progress("총괄표제부 읽는 중", 0, targets, shared, 0, 0, null);
        RegisterFileReader.readEach(directory.resolve(RECAP_FILE), columns -> {
            Recap row = RegisterRows.Recap.parse(columns);
            if (row != null && buildingByPnu.containsKey(row.pnu())) {
                recaps.computeIfAbsent(row.pnu(), key -> new ArrayList<>()).add(row);
            }
            return tick(lines, "총괄표제부 읽는 중", targets, shared);
        });
        if (!stopRequested) {
            RegisterFileReader.readEach(directory.resolve(TITLE_FILE), columns -> {
                Title row = RegisterRows.Title.parse(columns);
                if (row != null && buildingByPnu.containsKey(row.pnu())) {
                    titles.computeIfAbsent(row.pnu(), key -> new ArrayList<>()).add(row);
                }
                return tick(lines, "표제부 읽는 중", targets, shared);
            });
        }
        if (stopRequested) {
            progress = new Progress(null, lines[0], targets, shared, 0, 0, "중지 요청으로 멈춤 (넣은 것 없음)");
            return;
        }

        progress = new Progress("단지에 넣는 중", lines[0], targets, shared, 0, 0, null);
        List<Object[]> batch = new ArrayList<>();
        int updated = 0;
        for (Map.Entry<String, Long> entry : buildingByPnu.entrySet()) {
            RegisterSummary summary = RegisterSummary.of(
                    recaps.getOrDefault(entry.getKey(), List.of()), titles.getOrDefault(entry.getKey(), List.of()));
            if (summary.isEmpty()) {
                continue;
            }
            batch.add(arguments(entry.getValue(), summary));
            updated++;
            if (batch.size() == BATCH_SIZE) {
                save(batch);
                progress = new Progress("단지에 넣는 중", lines[0], targets, shared, updated, 0, null);
            }
        }
        save(batch);
        progress = new Progress(null, lines[0], targets, shared, updated, targets - updated, "끝까지 처리함");
        householdReconciler.reconcile();
        log.info("건축물대장 적재 끝: 대상 {}, 넣음 {}, 못 찾음 {}, PNU 겹쳐 건너뜀 {}", targets, updated, targets - updated, shared);
    }

    /** 단지 하나에 대장 값을 넣는다. 대장에 없는 항목(null)은 원래 값을 둔다. */
    void apply(long buildingId, RegisterSummary summary) {
        List<Object[]> one = new ArrayList<>();
        one.add(arguments(buildingId, summary));
        save(one);
    }

    private void save(List<Object[]> batch) {
        if (batch.isEmpty()) {
            return;
        }
        // 대장에 값이 있는 항목만 바꾸고, 바꾼 항목은 출처를 REGISTER 로 적는다.
        jdbcTemplate.batchUpdate("""
                update building b
                set household_count = coalesce(v.households, b.household_count),
                    household_count_source = case when v.households is null then b.household_count_source else 'REGISTER' end,
                    dong_count = coalesce(v.dongs, b.dong_count),
                    dong_count_source = case when v.dongs is null then b.dong_count_source else 'REGISTER' end,
                    parking_count = coalesce(v.parking, b.parking_count),
                    parking_count_source = case when v.parking is null then b.parking_count_source else 'REGISTER' end,
                    building_coverage_ratio = coalesce(v.coverage, b.building_coverage_ratio),
                    floor_area_ratio = coalesce(v.floor_area, b.floor_area_ratio),
                    approved_date = coalesce(v.approved, b.approved_date),
                    approved_date_source = case when v.approved is null then b.approved_date_source else 'REGISTER' end
                from (values (cast(? as integer), cast(? as integer), cast(? as integer), cast(? as numeric),
                              cast(? as numeric), cast(? as date), cast(? as bigint)))
                     as v(households, dongs, parking, coverage, floor_area, approved, id)
                where b.id = v.id
                """, batch);
        batch.clear();
    }

    private static Object[] arguments(long buildingId, RegisterSummary summary) {
        return new Object[] {
                summary.householdCount(), summary.dongCount(), summary.parkingCount(),
                summary.coverageRatio(), summary.floorAreaRatio(),
                summary.approvedDate() == null ? null : Date.valueOf(summary.approvedDate()), buildingId};
    }

    /** 읽은 줄 수를 올리고 가끔 진행 상황을 고친다. 중지 요청이 있으면 false. */
    private boolean tick(long[] lines, String step, int targets, int shared) {
        if (++lines[0] % LOG_EVERY_LINES == 0) {
            progress = new Progress(step, lines[0], targets, shared, 0, 0, null);
            log.info("건축물대장 {} {}줄", step, lines[0]);
        }
        return !stopRequested;
    }

    @PreDestroy
    void shutdown() {
        stopRequested = true;
        executor.shutdownNow();
    }
}
