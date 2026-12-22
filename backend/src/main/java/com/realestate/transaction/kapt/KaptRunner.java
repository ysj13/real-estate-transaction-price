package com.realestate.transaction.kapt;

import com.realestate.transaction.job.SingleRun;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 건물이 있는 시군구마다 K-apt 단지 목록(단지코드·이름·법정동 코드)을 받아 kapt_complex 에 넣는다.
 * 새 지역을 넣었을 때 한 번 돌리면 된다. 주소·세대수 같은 나머지 값은 자료실 파일({@link KaptFileLoader})로 넣는다.
 * 한 번에 하나만 돈다. 하루 호출 한도에 걸리면 멈추고, 다시 시작하면 처음부터 다시 받는다 (시군구 수만큼만 부른다).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KaptRunner {

    /**
     * 이 API 는 정상 요청의 절반 넘게 오류(HTTP_ERROR 04)를 돌려주고, 오류가 몇 초씩 몰려서 난다 (2026-12-22 확인).
     * 오래 기다렸다 부르는 것은 도움이 안 돼서, 짧게 쉬고 여러 번 다시 부른다.
     */
    private static final int MAX_ATTEMPTS = 20;
    private static final long RETRY_WAIT_MILLIS = 400;
    /** 호출 사이에 쉬는 시간(ms) */
    private static final long INTERVAL_MILLIS = 150;
    /** 목록을 받지 못한 시군구를 다시 받아 보는 바퀴 수 */
    private static final int ROUNDS = 4;

    private final KaptClient client;
    private final JdbcTemplate jdbcTemplate;

    private final SingleRun job = new SingleRun("kapt-runner");
    private volatile Progress progress = new Progress(0, 0, 0, null);

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param total      목록을 받을 시군구 수
     * @param processed  받은 시군구 수
     * @param failed     아직 받지 못한 시군구 수
     * @param stopReason 멈춘 이유. 도는 중이면 null
     */
    public record Progress(int total, int processed, int failed, String stopReason) {
    }

    /** @return 새로 시작했으면 true, 이미 돌고 있으면 false */
    public boolean start() {
        return job.start(() -> {
            try {
                run();
            } catch (RuntimeException e) {
                log.error("K-apt 단지 목록 받기가 예상하지 못한 오류로 멈췄습니다", e);
                Progress p = progress;
                progress = new Progress(p.total(), p.processed(), p.failed(),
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

    void run() {
        List<String> sigunguCodes = jdbcTemplate.queryForList(
                "select distinct sigungu_code from building order by sigungu_code", String.class);
        int total = sigunguCodes.size();
        int processed = 0;
        String stopReason = "끝까지 처리함";
        // 실패한 시군구는 한 바퀴 돈 뒤 다시 받아 본다. 오류가 한동안 몰려서 나기 때문에 바로 다시 부르는 것보다 잘 받힌다.
        rounds:
        for (int round = 1; round <= ROUNDS && !sigunguCodes.isEmpty(); round++) {
            List<String> failedCodes = new ArrayList<>();
            for (String sigunguCode : sigunguCodes) {
                if (job.stopRequested()) {
                    stopReason = "중지 요청으로 멈춤";
                    break rounds;
                }
                try {
                    saveList(withRetry(() -> client.fetchSigunguList(sigunguCode)));
                    processed++;
                } catch (KaptLimitExceededException e) {
                    stopReason = "하루 호출 한도 초과로 멈춤";
                    break rounds;
                } catch (RuntimeException e) {
                    failedCodes.add(sigunguCode);
                    log.warn("K-apt 단지 목록 받기 실패 (시군구 {}, {}번째 바퀴): {}", sigunguCode, round, e.getMessage());
                }
                progress = new Progress(total, processed, total - processed, null);
                if (!sleep(INTERVAL_MILLIS)) {
                    stopReason = "실행 스레드가 중단되어 멈춤";
                    break rounds;
                }
            }
            sigunguCodes = failedCodes;
        }
        progress = new Progress(total, processed, total - processed, stopReason);
        log.info("K-apt 단지 목록 받기 끝: 시군구 {} 중 {} 받음, {}", total, processed, stopReason);
    }

    void saveList(List<KaptClient.ListItem> items) {
        jdbcTemplate.batchUpdate("""
                insert into kapt_complex (kapt_code, name, legal_dong_code) values (?, ?, ?)
                on conflict (kapt_code) do update set name = excluded.name, legal_dong_code = excluded.legal_dong_code
                """, items.stream().map(item -> new Object[] {item.kaptCode(), item.name(), item.legalDongCode()}).toList());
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
        job.shutdown();
    }
}
