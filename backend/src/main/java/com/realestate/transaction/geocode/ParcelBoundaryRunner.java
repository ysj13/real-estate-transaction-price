package com.realestate.transaction.geocode;

import com.realestate.transaction.job.SingleRun;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 단지의 필지 경계를 받아 단지 경계(building_map.boundary)를 만든다. 단지 경계를 고치는 곳은 여기 하나뿐이다.
 * <ol>
 *   <li>단지의 대표 지번 필지를 building_parcel 에 넣는다 (부속지번은 부속지번 적재가 넣어 둔다).</li>
 *   <li>아직 찾아보지 않은 필지를 연속지적도에서 받는다. 없는 필지는 찾아봤다고만 적어 다시 부르지 않는다.</li>
 *   <li>단지마다 필지 경계를 합쳐 단지 경계로 넣는다. 마커에서 1km 넘게 떨어진 필지는 뺀다.
 *       합칠 필지가 둘이 안 되면 대표 지번 필지의 경계를 그대로 쓴다.</li>
 * </ol>
 * 좌표가 없는 단지(building_map 행이 없는 단지)는 경계를 넣을 곳이 없어 필지만 받아 둔다.
 * 한 번에 하나만 돈다. 하루 호출 한도에 걸리면 받은 것까지만 합치고 멈추며, 다시 시작하면 남은 필지부터 이어서 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ParcelBoundaryRunner {

    /** 마커에서 이보다 먼 필지는 단지 경계에 넣지 않는다 (m) */
    static final double MAX_DISTANCE_METERS = 1_000;
    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_WAIT_MILLIS = 1_000;
    /** 필지 사이에 쉬는 시간(ms) */
    private static final long INTERVAL_MILLIS = 30;

    private final VworldParcelClient parcelClient;
    private final JdbcTemplate jdbcTemplate;

    private final SingleRun job = new SingleRun("parcel-boundary-runner");
    private volatile Progress progress = new Progress(null, 0, 0, 0, 0, 0, 0, null);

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
        return job.start(() -> {
            try {
                run();
            } catch (RuntimeException e) {
                log.error("필지 경계 수집이 예상하지 못한 오류로 멈췄습니다", e);
                Progress p = progress;
                progress = new Progress(null, p.total(), p.processed(), p.found(), p.notFound(), p.failed(), p.merged(),
                        "예상하지 못한 오류: " + e.getClass().getSimpleName());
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

    /** 아직 연속지적도에서 찾아보지 않은 필지 수. */
    public int countUnchecked() {
        return jdbcTemplate.queryForObject("select count(*) from building_parcel where not checked", Integer.class);
    }

    void run() {
        addMainParcels();
        // 한 필지를 여러 단지가 같이 쓰기도 해서 PNU 로 한 번만 받는다
        List<String> targets = jdbcTemplate.queryForList(
                "select distinct pnu from building_parcel where not checked order by pnu", String.class);
        int processed = 0;
        int found = 0;
        int notFound = 0;
        int failed = 0;
        String stopReason = "끝까지 처리함";
        progress = new Progress("필지 경계 받는 중", targets.size(), 0, 0, 0, 0, 0, null);

        for (String pnu : targets) {
            if (job.stopRequested()) {
                stopReason = "중지 요청으로 멈춤";
                break;
            }
            try {
                if (collect(pnu)) {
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
                log.warn("필지 경계 받기 실패 (PNU {}): {}", pnu, e.getMessage());
            }
            processed++;
            progress = new Progress("필지 경계 받는 중", targets.size(), processed, found, notFound, failed, 0, null);
            if (processed % 1000 == 0) {
                log.info("필지 경계 수집 {} / {}", processed, targets.size());
            }
            if (!SingleRun.sleep(INTERVAL_MILLIS)) {
                stopReason = "실행 스레드가 중단되어 멈춤";
                break;
            }
        }

        progress = new Progress("단지 경계로 합치는 중", targets.size(), processed, found, notFound, failed, 0, null);
        int merged = mergeAll();
        progress = new Progress(null, targets.size(), processed, found, notFound, failed, merged, stopReason);
        log.info("필지 경계 수집 끝: 받은 필지 {}, 없는 필지 {}, 실패 {}, 바뀐 단지 경계 {}", found, notFound, failed, merged);
    }

    /** 단지의 대표 지번 필지가 building_parcel 에 없으면 넣는다. */
    void addMainParcels() {
        jdbcTemplate.update("""
                insert into building_parcel (building_id, pnu)
                select building_id, pnu from building_address where is_main and pnu is not null
                on conflict (building_id, pnu) do nothing
                """);
    }

    /**
     * 필지 하나의 경계를 받아 저장한다.
     *
     * @return 받아서 저장했으면 true, 연속지적도에 없으면 false
     */
    boolean collect(String pnu) {
        Optional<String> boundary = fetchWithRetry(pnu);
        jdbcTemplate.update("update building_parcel set boundary = cast(? as jsonb), checked = true where pnu = ? and not checked",
                boundary.orElse(null), pnu);
        return boundary.isPresent();
    }

    /** @return 경계가 바뀐 단지 수 */
    int mergeAll() {
        // 경계가 있는 필지가 둘이 안 되는 단지는 대표 지번 필지의 경계가 곧 단지 경계다
        int changed = jdbcTemplate.update("""
                update building_map m set boundary = p.boundary
                from building_address a
                join building_parcel p on p.building_id = a.building_id and p.pnu = a.pnu
                where a.building_id = m.building_id and a.is_main
                  and p.boundary is not null and m.boundary is distinct from p.boundary
                  and (select count(*) from building_parcel x
                       where x.building_id = m.building_id and x.boundary is not null) < 2
                """);
        List<Long> buildingIds = jdbcTemplate.queryForList("""
                select p.building_id
                from building_parcel p
                join building_map m on m.building_id = p.building_id
                where p.boundary is not null
                group by p.building_id
                having count(*) > 1
                order by p.building_id
                """, Long.class);
        for (Long buildingId : buildingIds) {
            try {
                if (merge(buildingId)) {
                    changed++;
                }
            } catch (RuntimeException e) {
                log.warn("단지 경계 합치기 실패 (건물 {}): {}", buildingId, e.getMessage());
            }
        }
        return changed;
    }

    /**
     * 단지 하나의 필지 경계를 합쳐 단지 경계로 넣는다.
     *
     * @return 단지 경계가 바뀌었으면 true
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
        String union = near.size() < 2 ? null : ParcelUnion.union(near);
        if (union == null) {
            // 합칠 것이 없으면 대표 지번 필지의 경계를 쓴다. 대표 지번 경계도 없으면 그대로 둔다
            union = jdbcTemplate.query("""
                    select p.boundary::text from building_address a
                    join building_parcel p on p.building_id = a.building_id and p.pnu = a.pnu
                    where a.building_id = ? and a.is_main and p.boundary is not null
                    """, rs -> rs.next() ? rs.getString(1) : null, buildingId);
            if (union == null) {
                return false;
            }
        }
        return jdbcTemplate.update("""
                update building_map set boundary = cast(? as jsonb)
                where building_id = ? and boundary is distinct from cast(? as jsonb)
                """, union, buildingId, union) > 0;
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
                if (attempt < MAX_ATTEMPTS && !SingleRun.sleep(RETRY_WAIT_MILLIS * attempt)) {
                    break;
                }
            }
        }
        throw last;
    }

    @PreDestroy
    void shutdown() {
        job.shutdown();
    }
}
