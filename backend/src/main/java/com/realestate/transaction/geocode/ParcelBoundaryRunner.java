package com.realestate.transaction.geocode;

import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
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
 * 부속지번이 있는 단지의 경계를 필지 여러 개로 다시 만든다. building_parcel 은 부속지번 적재가 채워 둔다.
 * <ol>
 *   <li>대표 지번 필지는 이미 받아 둔 단지 경계(building_map.boundary, 출처 VWORLD_PARCEL)를 옮겨 쓴다.</li>
 *   <li>아직 찾아보지 않은 필지를 연속지적도에서 받는다. 없는 필지는 찾아봤다고만 적어 다시 부르지 않는다.</li>
 *   <li>단지마다 필지 경계를 합쳐 building_map.boundary 에 넣는다 (출처 VWORLD_PARCELS).
 *       마커에서 1km 넘게 떨어진 필지는 뺀다. 경계가 있는 필지가 하나뿐인 단지는 그대로 둔다.</li>
 * </ol>
 * 한 번에 하나만 돈다. 하루 호출 한도에 걸리면 받은 것까지만 합치고 멈추며, 다시 시작하면 남은 필지부터 이어서 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ParcelBoundaryRunner {

    static final String SOURCE = "VWORLD_PARCELS";
    /** 마커에서 이보다 먼 필지는 단지 경계에 넣지 않는다 (m) */
    static final double MAX_DISTANCE_METERS = 1_000;
    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_WAIT_MILLIS = 1_000;
    /** 필지 사이에 쉬는 시간(ms) */
    private static final long INTERVAL_MILLIS = 30;

    private final VworldParcelClient parcelClient;
    private final JdbcTemplate jdbcTemplate;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "parcel-boundary-runner");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean stopRequested;
    private volatile Progress progress = new Progress(null, 0, 0, 0, 0, 0, 0, null);

    /** 경계를 받을 필지 하나. */
    record Target(long id, String pnu) {
    }

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param step       지금 하는 일. 끝났으면 null
     * @param total      이번 실행에서 받아야 했던 필지 수
     * @param processed  처리한 필지 수
     * @param found      경계를 받아 저장한 필지 수
     * @param notFound   연속지적도에 없는 필지 수
     * @param failed     오류로 건너뛴 필지 수
     * @param merged     경계를 다시 만든 단지 수
     * @param stopReason 멈춘 이유. 도는 중이면 null
     */
    public record Progress(String step, int total, int processed, int found, int notFound, int failed, int merged,
                           String stopReason) {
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
                log.error("필지 경계 수집이 예상하지 못한 오류로 멈췄습니다", e);
                Progress p = progress;
                progress = new Progress(null, p.total(), p.processed(), p.found(), p.notFound(), p.failed(), p.merged(),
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

    /** 아직 연속지적도에서 찾아보지 않은 필지 수. */
    public int countUnchecked() {
        return jdbcTemplate.queryForObject("select count(*) from building_parcel where not checked", Integer.class);
    }

    void run() {
        copyMainParcels();
        List<Target> targets = jdbcTemplate.query("select id, pnu from building_parcel where not checked order by id",
                (rs, rowNum) -> new Target(rs.getLong("id"), rs.getString("pnu")));
        int processed = 0;
        int found = 0;
        int notFound = 0;
        int failed = 0;
        String stopReason = "끝까지 처리함";
        progress = new Progress("필지 경계 받는 중", targets.size(), 0, 0, 0, 0, 0, null);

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
                log.warn("필지 경계 받기 실패 (PNU {}): {}", target.pnu(), e.getMessage());
            }
            processed++;
            progress = new Progress("필지 경계 받는 중", targets.size(), processed, found, notFound, failed, 0, null);
            if (processed % 1000 == 0) {
                log.info("필지 경계 수집 {} / {}", processed, targets.size());
            }
            if (!sleep(INTERVAL_MILLIS)) {
                stopReason = "실행 스레드가 중단되어 멈춤";
                break;
            }
        }

        progress = new Progress("단지 경계로 합치는 중", targets.size(), processed, found, notFound, failed, 0, null);
        int merged = mergeAll();
        progress = new Progress(null, targets.size(), processed, found, notFound, failed, merged, stopReason);
        log.info("필지 경계 수집 끝: 받은 필지 {}, 없는 필지 {}, 실패 {}, 다시 만든 단지 경계 {}", found, notFound, failed, merged);
    }

    /** 대표 지번 필지는 새로 받지 않고, 단지 경계로 받아 둔 것을 옮긴다. */
    void copyMainParcels() {
        jdbcTemplate.update("""
                update building_parcel p set boundary = m.boundary, checked = true
                from building_map m, building_address a
                where m.building_id = p.building_id and a.building_id = p.building_id
                  and a.is_main and a.pnu = p.pnu
                  and m.boundary is not null and m.boundary_source = ?
                  and p.boundary is null
                """, BuildingBoundaryRunner.SOURCE);
    }

    /**
     * 필지 하나의 경계를 받아 저장한다.
     *
     * @return 받아서 저장했으면 true, 연속지적도에 없으면 false
     */
    boolean collect(Target target) {
        Optional<String> boundary = fetchWithRetry(target.pnu());
        jdbcTemplate.update("update building_parcel set boundary = cast(? as jsonb), checked = true where id = ?",
                boundary.orElse(null), target.id());
        return boundary.isPresent();
    }

    /** @return 경계를 다시 만든 단지 수 */
    int mergeAll() {
        List<Long> buildingIds = jdbcTemplate.queryForList("""
                select p.building_id
                from building_parcel p
                join building_map m on m.building_id = p.building_id
                where p.boundary is not null
                group by p.building_id
                having count(*) > 1
                order by p.building_id
                """, Long.class);
        int merged = 0;
        for (Long buildingId : buildingIds) {
            try {
                if (merge(buildingId)) {
                    merged++;
                }
            } catch (RuntimeException e) {
                log.warn("단지 경계 합치기 실패 (건물 {}): {}", buildingId, e.getMessage());
            }
        }
        return merged;
    }

    /**
     * 단지 하나의 필지 경계를 합쳐 단지 경계로 넣는다.
     *
     * @return 넣었으면 true, 합칠 필지가 둘 미만이면 false
     */
    boolean merge(long buildingId) {
        double[] marker = jdbcTemplate.queryForObject("select latitude, longitude from building_map where building_id = ?",
                (rs, rowNum) -> new double[] {rs.getDouble("latitude"), rs.getDouble("longitude")}, buildingId);
        List<String> boundaries = jdbcTemplate.queryForList(
                "select boundary::text from building_parcel where building_id = ? and boundary is not null order by id",
                String.class, buildingId);
        List<String> near = new ArrayList<>();
        for (String boundary : boundaries) {
            if (ParcelUnion.distanceMeters(boundary, marker[0], marker[1]) <= MAX_DISTANCE_METERS) {
                near.add(boundary);
            }
        }
        if (near.size() < 2) {
            return false;
        }
        String union = ParcelUnion.union(near);
        if (union == null) {
            return false;
        }
        jdbcTemplate.update("update building_map set boundary = cast(? as jsonb), boundary_source = ? where building_id = ?",
                union, SOURCE, buildingId);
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
