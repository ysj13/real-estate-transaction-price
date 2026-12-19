package com.realestate.transaction.geocode;

import com.realestate.transaction.geocode.VworldGeocodeClient.AddressType;
import com.realestate.transaction.geocode.VworldGeocodeClient.Point;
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
 * 좌표가 없는 건물의 좌표를 찾아 building_map 에 넣는다.
 * <ul>
 *   <li>지번 주소(시군구 + 법정동 + 지번)로 먼저 찾고, 못 찾으면 도로명 주소로 찾는다.</li>
 *   <li>둘 다 못 찾은 건물은 행을 만들지 않는다. 다음 실행 때 다시 시도한다.</li>
 *   <li>한 번에 하나만 돈다. 하루 호출 한도에 걸리면 멈추고, 다시 시작하면 남은 건물부터 이어서 한다.</li>
 * </ul>
 * 시군구 이름은 collection_target.name 을 쓴다 (예: 경기도 수원시 장안구).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BuildingGeocodeRunner {

    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_WAIT_MILLIS = 1_000;
    /** 건물 사이에 쉬는 시간(ms) */
    private static final long INTERVAL_MILLIS = 30;

    private final VworldGeocodeClient geocodeClient;
    private final JdbcTemplate jdbcTemplate;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "geocode-runner");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean stopRequested;
    private volatile Progress progress = new Progress(0, 0, 0, 0, 0, 0, null);

    /** 좌표를 찾을 건물 하나. */
    record Target(long buildingId, String sigunguName, String legalDongName, String jibun, String roadAddress) {
    }

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param total       이번 실행에서 좌표를 찾아야 했던 건물 수
     * @param processed   처리한 건물 수
     * @param foundParcel 지번 주소로 찾은 수
     * @param foundRoad   도로명 주소로 찾은 수
     * @param notFound    둘 다 못 찾은 수
     * @param failed      오류로 건너뛴 수
     * @param stopReason  멈춘 이유. 도는 중이면 null
     */
    public record Progress(int total, int processed, int foundParcel, int foundRoad, int notFound, int failed,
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
                log.error("좌표 수집이 예상하지 못한 오류로 멈췄습니다", e);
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

    /** 좌표가 없는 건물 수. */
    public int countMissing() {
        return jdbcTemplate.queryForObject(
                "select count(*) from building b where not exists (select 1 from building_map m where m.building_id = b.id)",
                Integer.class);
    }

    void run() {
        List<Target> targets = jdbcTemplate.query("""
                select b.id, t.name as sigungu_name, b.legal_dong_name, b.jibun, b.road_address
                from building b
                join collection_target t on t.sigungu_code = b.sigungu_code
                where not exists (select 1 from building_map m where m.building_id = b.id)
                order by b.id
                """,
                (rs, rowNum) -> new Target(rs.getLong("id"), rs.getString("sigungu_name"),
                        rs.getString("legal_dong_name"), rs.getString("jibun"), rs.getString("road_address")));
        int processed = 0;
        int foundParcel = 0;
        int foundRoad = 0;
        int notFound = 0;
        int failed = 0;
        String stopReason = "끝까지 처리함";
        progress = new Progress(targets.size(), 0, 0, 0, 0, 0, null);

        for (Target target : targets) {
            if (stopRequested) {
                stopReason = "중지 요청으로 멈춤";
                break;
            }
            try {
                String source = locate(target);
                if (source == null) {
                    notFound++;
                } else if (source.equals("VWORLD_PARCEL")) {
                    foundParcel++;
                } else {
                    foundRoad++;
                }
            } catch (VworldLimitExceededException e) {
                log.warn("브이월드 하루 호출 한도에 걸려 멈춥니다");
                stopReason = "하루 호출 한도 초과로 멈춤";
                break;
            } catch (RuntimeException e) {
                failed++;
                log.warn("좌표 찾기 실패 (건물 {}): {}", target.buildingId(), e.getMessage());
            }
            processed++;
            progress = new Progress(targets.size(), processed, foundParcel, foundRoad, notFound, failed, null);
            if (processed % 500 == 0) {
                log.info("좌표 수집 {} / {}", processed, targets.size());
            }
            if (!sleep(INTERVAL_MILLIS)) {
                stopReason = "실행 스레드가 중단되어 멈춤";
                break;
            }
        }
        progress = withReason(stopReason);
    }

    /**
     * 건물 하나의 좌표를 찾아 저장한다.
     *
     * @return 좌표 출처(VWORLD_PARCEL, VWORLD_ROAD). 못 찾았으면 null
     */
    String locate(Target target) {
        if (target.jibun() != null) {
            String address = target.sigunguName() + " " + target.legalDongName() + " " + target.jibun();
            Optional<Point> point = geocodeWithRetry(address, AddressType.PARCEL);
            if (point.isPresent()) {
                save(target.buildingId(), point.get(), "VWORLD_PARCEL");
                return "VWORLD_PARCEL";
            }
        }
        if (target.roadAddress() != null) {
            String address = target.sigunguName() + " " + target.roadAddress();
            Optional<Point> point = geocodeWithRetry(address, AddressType.ROAD);
            if (point.isPresent()) {
                save(target.buildingId(), point.get(), "VWORLD_ROAD");
                return "VWORLD_ROAD";
            }
        }
        return null;
    }

    private Optional<Point> geocodeWithRetry(String address, AddressType type) {
        VworldApiException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return geocodeClient.geocode(address, type);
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

    private void save(long buildingId, Point point, String source) {
        jdbcTemplate.update("""
                insert into building_map (building_id, latitude, longitude, source)
                values (?, ?, ?, ?)
                on conflict (building_id) do nothing
                """, buildingId, point.latitude(), point.longitude(), source);
    }

    private Progress withReason(String stopReason) {
        Progress current = progress;
        return new Progress(current.total(), current.processed(), current.foundParcel(), current.foundRoad(),
                current.notFound(), current.failed(), stopReason);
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
