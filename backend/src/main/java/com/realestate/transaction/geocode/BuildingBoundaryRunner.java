package com.realestate.transaction.geocode;

import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 단지 경계가 없는 건물의 경계를 찾아 building_map.boundary 에 넣는다.
 * <ul>
 *   <li>건물의 대표 지번 PNU(building_address.is_main)로 연속지적도의 필지 하나를 받아 그대로 경계로 쓴다.</li>
 *   <li>좌표가 없는 건물(building_map 행이 없는 건물)은 대상이 아니다.</li>
 *   <li>필지를 못 찾은 건물은 그대로 둔다. 다음 실행 때 다시 시도한다.</li>
 *   <li>한 번에 하나만 돈다. 하루 호출 한도에 걸리면 멈추고, 다시 시작하면 남은 건물부터 이어서 한다.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BuildingBoundaryRunner {

    static final String SOURCE = "VWORLD_PARCEL";
    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_WAIT_MILLIS = 1_000;
    /** 건물 사이에 쉬는 시간(ms) */
    private static final long INTERVAL_MILLIS = 30;

    private final VworldParcelClient parcelClient;
    private final JdbcTemplate jdbcTemplate;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "boundary-runner");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean stopRequested;
    private volatile Progress progress = new Progress(0, 0, 0, 0, 0, null);

    /** 경계를 찾을 건물 하나. */
    record Target(long buildingId, String pnu) {
    }

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param total      이번 실행에서 경계를 찾아야 했던 건물 수
     * @param processed  처리한 건물 수
     * @param found      경계를 찾아 저장한 수
     * @param notFound   필지를 못 찾은 수
     * @param failed     오류로 건너뛴 수
     * @param stopReason 멈춘 이유. 도는 중이면 null
     */
    public record Progress(int total, int processed, int found, int notFound, int failed, String stopReason) {
    }

    /** @return 새로 시작했으면 true, 이미 돌고 있으면 false */
    public boolean start() {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        stopRequested = false;
        executor.submit(() -> {
            try {
                run();
            } catch (RuntimeException e) {
                log.error("단지 경계 수집이 예상하지 못한 오류로 멈췄습니다", e);
                progress = withReason("예상하지 못한 오류: " + e.getClass().getSimpleName());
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

    /** 좌표는 있는데 경계가 없는 건물 수. */
    public int countMissing() {
        return jdbcTemplate.queryForObject("select count(*) from building_map where boundary is null", Integer.class);
    }

    void run() {
        List<Target> targets = jdbcTemplate.query("""
                select m.building_id, a.pnu
                from building_map m
                join building_address a on a.building_id = m.building_id and a.is_main
                where m.boundary is null and a.pnu is not null
                order by m.building_id
                """,
                (rs, rowNum) -> new Target(rs.getLong("building_id"), rs.getString("pnu")));
        int processed = 0;
        int found = 0;
        int notFound = 0;
        int failed = 0;
        String stopReason = "끝까지 처리함";
        progress = new Progress(targets.size(), 0, 0, 0, 0, null);

        for (Target target : targets) {
            if (stopRequested) {
                stopReason = "중지 요청으로 멈춤";
                break;
            }
            try {
                if (collect(target)) {
                    found++;
                } else {
                    notFound++;
                }
            } catch (VworldLimitExceededException e) {
                log.warn("브이월드 하루 호출 한도에 걸려 멈춥니다");
                stopReason = "하루 호출 한도 초과로 멈춤";
                break;
            } catch (RuntimeException e) {
                failed++;
                log.warn("단지 경계 찾기 실패 (건물 {}): {}", target.buildingId(), e.getMessage());
            }
            processed++;
            progress = new Progress(targets.size(), processed, found, notFound, failed, null);
            if (processed % 500 == 0) {
                log.info("단지 경계 수집 {} / {}", processed, targets.size());
            }
            if (!sleep(INTERVAL_MILLIS)) {
                stopReason = "실행 스레드가 중단되어 멈춤";
                break;
            }
        }
        progress = withReason(stopReason);
    }

    /**
     * 건물 하나의 경계를 찾아 저장한다.
     *
     * @return 찾아서 저장했으면 true, 필지를 못 찾았으면 false
     */
    boolean collect(Target target) {
        Optional<String> boundary = fetchWithRetry(target.pnu());
        if (boundary.isEmpty()) {
            return false;
        }
        jdbcTemplate.update("""
                update building_map set boundary = cast(? as jsonb), boundary_source = ?
                where building_id = ? and boundary is null
                """, boundary.get(), SOURCE, target.buildingId());
        return true;
    }

    private Optional<String> fetchWithRetry(String pnu) {
        VworldApiException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return parcelClient.fetchBoundary(pnu);
            } catch (VworldLimitExceededException e) {
                throw e;
            } catch (VworldApiException e) {
                last = e;
                if (attempt < MAX_ATTEMPTS && !sleep(RETRY_WAIT_MILLIS * attempt)) {
                    break;
                }
            }
        }
        throw last;
    }

    private Progress withReason(String stopReason) {
        Progress current = progress;
        return new Progress(current.total(), current.processed(), current.found(), current.notFound(), current.failed(), stopReason);
    }

    private static boolean sleep(long millis) {
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @PreDestroy
    void shutdown() {
        stopRequested = true;
        executor.shutdownNow();
    }
}
