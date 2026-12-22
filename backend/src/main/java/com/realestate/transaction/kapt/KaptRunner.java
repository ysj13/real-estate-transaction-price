package com.realestate.transaction.kapt;

import jakarta.annotation.PreDestroy;
import java.sql.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * K-apt 단지를 받아 kapt_complex 에 넣고 건물과 연결한다.
 * <ol>
 *   <li>건물이 있는 시군구마다 단지 목록을 받는다.</li>
 *   <li>아직 불러 보지 않은 단지의 기본정보를 받는다.
 *       세대수가 빈 건물이 있는 법정동의 단지부터, 그다음 건물이 있는 법정동의 단지 순서다.</li>
 *   <li>{@link KaptLinker} 로 건물과 연결하고 빈 항목을 채운다.</li>
 *   <li>연결한 건물의 주차대수가 비어 있는 단지만 상세정보를 받아 주차대수를 채운다.</li>
 * </ol>
 * 한 번에 하나만 돈다. 하루 호출 한도에 걸리면 받은 것까지만 연결하고 멈추며, 다시 시작하면 남은 단지부터 이어서 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KaptRunner {

    private static final String FINISHED = "끝까지 처리함";
    /**
     * 이 API 는 정상 요청의 절반 넘게 오류(HTTP_ERROR 04)를 돌려주고, 오류가 몇 초씩 몰려서 난다 (2026-12-22 확인).
     * 오래 기다렸다 부르는 것은 도움이 안 돼서, 짧게 쉬고 여러 번 다시 부른다.
     */
    private static final int MAX_ATTEMPTS = 20;
    private static final long RETRY_WAIT_MILLIS = 400;
    /** 호출 사이에 쉬는 시간(ms) */
    private static final long INTERVAL_MILLIS = 150;
    /** 목록을 받지 못한 시군구를 다시 받아 보는 바퀴 수 */
    private static final int LIST_ROUNDS = 4;
    /** 단지가 이만큼 잇달아 실패하면 서비스 장애로 보고 멈춘다 */
    private static final int MAX_CONSECUTIVE_FAILURES = 15;

    private final KaptClient client;
    private final KaptLinker linker;
    private final JdbcTemplate jdbcTemplate;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "kapt-runner");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean stopRequested;
    private volatile Progress progress = new Progress(null, 0, 0, 0, 0, 0, null, null);

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param step        지금 하는 일. 끝났으면 null
     * @param listFailed  목록을 받지 못한 시군구 수
     * @param total       이번 실행에서 불러야 했던 횟수 (기본정보 단지 수 + 상세정보 단지 수)
     * @param processed   처리한 횟수
     * @param notFound    K-apt 에 정보가 없던 단지 수
     * @param failed      오류로 건너뛴 단지 수
     * @param linkResult  연결·채움 결과. 아직 하지 않았으면 null
     * @param stopReason  멈춘 이유. 도는 중이면 null
     */
    public record Progress(String step, int listFailed, int total, int processed, int notFound, int failed,
                           KaptLinker.Result linkResult, String stopReason) {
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
                log.error("K-apt 적재가 예상하지 못한 오류로 멈췄습니다", e);
                Progress p = progress;
                progress = new Progress(null, p.listFailed(), p.total(), p.processed(), p.notFound(), p.failed(),
                        p.linkResult(), "예상하지 못한 오류: " + e.getClass().getSimpleName());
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

    /** 아직 기본정보를 불러 보지 않은 단지 수. */
    public int countUnchecked() {
        return jdbcTemplate.queryForObject(
                "select count(*) from kapt_complex where not basis_checked", Integer.class);
    }

    void run() {
        String stopReason = null;
        int listFailed = 0;
        progress = new Progress("단지 목록 받는 중", 0, 0, 0, 0, 0, null, null);
        List<String> sigunguCodes = jdbcTemplate.queryForList(
                "select distinct sigungu_code from building order by sigungu_code", String.class);
        // 실패한 시군구는 한 바퀴 돈 뒤 다시 받아 본다. 오류가 한동안 몰려서 나기 때문에 바로 다시 부르는 것보다 잘 받힌다.
        for (int round = 1; round <= LIST_ROUNDS && stopReason == null && !sigunguCodes.isEmpty(); round++) {
            List<String> failedCodes = new ArrayList<>();
            for (String sigunguCode : sigunguCodes) {
                if (stopRequested) {
                    stopReason = "중지 요청으로 멈춤";
                    break;
                }
                try {
                    saveList(withRetry(() -> client.fetchSigunguList(sigunguCode)));
                } catch (KaptLimitExceededException e) {
                    stopReason = "하루 호출 한도 초과로 멈춤";
                    break;
                } catch (RuntimeException e) {
                    failedCodes.add(sigunguCode);
                    log.warn("K-apt 단지 목록 받기 실패 (시군구 {}, {}번째 바퀴): {}", sigunguCode, round, e.getMessage());
                }
                progress = new Progress("단지 목록 받는 중", failedCodes.size(), 0, 0, 0, 0, null, null);
                if (!sleep(INTERVAL_MILLIS)) {
                    stopReason = "실행 스레드가 중단되어 멈춤";
                    break;
                }
            }
            sigunguCodes = failedCodes;
            listFailed = failedCodes.size();
        }

        Counts counts = new Counts(listFailed);
        if (stopReason == null) {
            stopReason = collectAll("기본정보 받는 중", findBasisTargets(), this::collectBasis, counts);
        }
        if (FINISHED.equals(stopReason)) {
            // 주차대수가 빈 건물을 알려면 먼저 연결해야 한다.
            progress = counts.progress("건물과 연결하는 중");
            linker.link();
            stopReason = collectAll("주차대수 받는 중", findDetailTargets(), this::collectDetail, counts);
        }

        progress = counts.progress("건물과 연결하는 중");
        KaptLinker.Result linkResult = linker.link();
        progress = new Progress(null, counts.listFailed, counts.total, counts.processed, counts.notFound, counts.failed,
                linkResult, stopReason);
        log.info("K-apt 적재 끝: 단지 {} 중 {} 처리, 없음 {}, 실패 {}, {}", counts.total, counts.processed, counts.notFound,
                counts.failed, stopReason);
    }

    /** 이번 실행에서 센 수. 기본정보 단계와 주차대수 단계를 합쳐 센다. */
    private static final class Counts {
        private final int listFailed;
        private int total;
        private int processed;
        private int notFound;
        private int failed;

        private Counts(int listFailed) {
            this.listFailed = listFailed;
        }

        private Progress progress(String step) {
            return new Progress(step, listFailed, total, processed, notFound, failed, null, null);
        }
    }

    /**
     * 단지마다 정보를 받는다.
     *
     * @param collector 단지 코드를 받아 저장하고, K-apt 에 정보가 있었으면 true 를 돌려준다
     * @return 멈춘 이유
     */
    private String collectAll(String step, List<String> kaptCodes, Predicate<String> collector, Counts counts) {
        counts.total += kaptCodes.size();
        progress = counts.progress(step);
        int consecutiveFailures = 0;
        for (String kaptCode : kaptCodes) {
            if (stopRequested) {
                return "중지 요청으로 멈춤";
            }
            try {
                if (!collector.test(kaptCode)) {
                    counts.notFound++;
                }
                consecutiveFailures = 0;
            } catch (KaptLimitExceededException e) {
                log.warn("K-apt 하루 호출 한도에 걸려 멈춥니다");
                return "하루 호출 한도 초과로 멈춤";
            } catch (RuntimeException e) {
                counts.failed++;
                log.warn("K-apt 단지 정보 받기 실패 ({}): {}", kaptCode, e.getMessage());
                if (++consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                    return "단지 " + MAX_CONSECUTIVE_FAILURES + "개가 잇달아 실패해 멈춤";
                }
            }
            counts.processed++;
            progress = counts.progress(step);
            if (counts.processed % 500 == 0) {
                log.info("K-apt {} {} / {}", step, counts.processed, counts.total);
            }
            if (!sleep(INTERVAL_MILLIS)) {
                return "실행 스레드가 중단되어 멈춤";
            }
        }
        return FINISHED;
    }

    void saveList(List<KaptClient.ListItem> items) {
        jdbcTemplate.batchUpdate("""
                insert into kapt_complex (kapt_code, name, legal_dong_code) values (?, ?, ?)
                on conflict (kapt_code) do update set name = excluded.name, legal_dong_code = excluded.legal_dong_code
                """, items.stream().map(item -> new Object[] {item.kaptCode(), item.name(), item.legalDongCode()}).toList());
    }

    /**
     * 기본정보를 아직 불러 보지 않은 단지. 세대수가 빈 건물이 있는 법정동의 단지가 먼저, 그다음 건물이 있는 법정동의 단지가 온다.
     */
    List<String> findBasisTargets() {
        return jdbcTemplate.queryForList("""
                select k.kapt_code
                from kapt_complex k
                left join (
                    select sigungu_code || legal_dong_code as code, bool_or(household_count is null) as missing
                    from building group by 1
                ) d on d.code = k.legal_dong_code
                where not k.basis_checked
                order by coalesce(d.missing, false) desc, (d.code is not null) desc, k.kapt_code
                """, String.class);
    }

    /** 상세정보는 주차대수에만 쓰므로, 연결한 건물의 주차대수가 비어 있는 단지만 받는다. */
    List<String> findDetailTargets() {
        return jdbcTemplate.queryForList("""
                select k.kapt_code
                from kapt_complex k
                join building b on b.id = k.building_id
                where not k.detail_checked and b.parking_count is null
                order by k.kapt_code
                """, String.class);
    }

    /** @return K-apt 에 기본정보가 있으면 true */
    boolean collectBasis(String kaptCode) {
        KaptClient.Basis b = withRetry(() -> client.fetchBasis(kaptCode)).orElse(null);
        jdbcTemplate.update("""
                update kapt_complex
                set address = ?, jibun = ?, road_address = ?, household_count = ?, ho_count = ?, dong_count = ?,
                    approved_date = ?, basis = cast(? as jsonb), basis_checked = true
                where kapt_code = ?
                """, b == null ? null : b.address(), b == null ? null : b.jibun(), b == null ? null : b.roadAddress(),
                b == null ? null : b.householdCount(), b == null ? null : b.hoCount(), b == null ? null : b.dongCount(),
                b == null || b.approvedDate() == null ? null : Date.valueOf(b.approvedDate()),
                b == null ? null : b.raw(), kaptCode);
        return b != null;
    }

    /** @return K-apt 에 상세정보가 있으면 true */
    boolean collectDetail(String kaptCode) {
        KaptClient.Detail d = withRetry(() -> client.fetchDetail(kaptCode)).orElse(null);
        jdbcTemplate.update(
                "update kapt_complex set parking_count = ?, detail = cast(? as jsonb), detail_checked = true where kapt_code = ?",
                d == null ? null : d.parkingCount(), d == null ? null : d.raw(), kaptCode);
        return d != null;
    }

    private <T> T withRetry(Supplier<T> call) {
        KaptApiException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return call.get();
            } catch (KaptLimitExceededException e) {
                throw e;
            } catch (KaptApiException e) {
                last = e;
                if (attempt < MAX_ATTEMPTS && !sleep(RETRY_WAIT_MILLIS)) {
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
