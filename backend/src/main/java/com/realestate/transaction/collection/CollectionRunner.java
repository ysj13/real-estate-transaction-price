package com.realestate.transaction.collection;

import com.realestate.transaction.collection.CollectionJobStore.FailedJob;
import com.realestate.transaction.collection.CollectionJobStore.Job;
import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.job.SingleRun;
import jakarta.annotation.PreDestroy;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 대기 중인 수집 작업을 하나씩 실행한다. 작업 하나는 호출 → 원본 저장 → 서비스 테이블 반영이다.
 * 받는 API({@link TradeSource})가 여럿이어도 실행기는 하나이고, 대기 작업을 API 를 가리지 않고 차례로 한다.
 * <ul>
 *   <li>한 번에 하나만 돈다. 도는 중에 다시 시작을 요청하면 무시한다.</li>
 *   <li>하루 호출 한도(코드 22)에 걸리면 그 작업을 대기로 돌리고 멈춘다. 다음 날 다시 시작하면 이어서 한다.
 *       한도는 API 마다 따로지만, 어느 하나가 걸려도 전체를 멈춘다.</li>
 *   <li>그 밖의 오류는 3번까지 다시 해 보고, 그래도 안 되면 실패로 기록하고 다음 작업으로 넘어간다.</li>
 * </ul>
 * 지금은 관리용 API 로 수동 실행한다. 주기 실행(스케줄러)은 나중에 붙인다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CollectionRunner {

    private static final DateTimeFormatter YEAR_MONTH = DateTimeFormatter.ofPattern("yyyyMM");
    private static final int MAX_ATTEMPTS = 3;
    /** 다시 시도하기 전에 쉬는 시간(ms). 시도할 때마다 배로 늘린다. */
    private static final long RETRY_WAIT_MILLIS = 2_000;
    /** 작업 사이에 쉬는 시간(ms). 외부 API 를 몰아서 부르지 않으려고 둔다. */
    private static final long JOB_INTERVAL_MILLIS = 50;
    private static final int ERROR_MESSAGE_MAX_LENGTH = 1_000;

    private final CollectionJobStore jobStore;
    private final TradeCollectService tradeCollectService;
    private final TradeApplyService tradeApplyService;

    private final SingleRun job = new SingleRun("collection-runner");
    /** 마지막으로 멈춘 이유. 상태 조회에서 보여 준다. */
    private volatile String lastStopReason;

    /**
     * 한 거래 종류, 한 주거 형태의 거래를 받는 계약월 범위의 작업을 대기 상태로 만든다 (양 끝 포함).
     * 대상은 collection_target 에서 켜져 있는 시군구 전부다.
     *
     * @return 대기로 만든 작업 수
     * @throws IllegalArgumentException 그런 API 를 받지 않거나 시작 월이 끝 월보다 늦을 때
     */
    public int enqueue(TradeKind kind, HousingType housingType, YearMonth from, YearMonth to) {
        TradeSource source = TradeSource.of(kind, housingType);
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("시작 월이 끝 월보다 늦습니다: " + from + " ~ " + to);
        }
        int count = 0;
        for (YearMonth month = from; !month.isAfter(to); month = month.plusMonths(1)) {
            count += jobStore.enqueue(source.name(), month.format(YEAR_MONTH));
        }
        return count;
    }

    /**
     * 실패한 작업을 모두 다시 대기로 돌린다. 실행은 {@link #start()} 로 따로 시작한다.
     *
     * @return 대기로 돌린 작업 수
     */
    public int retryFailed() {
        return jobStore.retryFailed();
    }

    /** API 마다 상태별 작업 수. */
    public Map<String, Map<String, Integer>> jobCounts() {
        return jobStore.countBySourceAndStatus();
    }

    /** 실패한 작업을 최근 계약월부터 limit 개까지. */
    public List<FailedJob> failedJobs(int limit) {
        return jobStore.findFailed(limit);
    }

    /**
     * 대기 작업 실행을 뒤에서 시작한다.
     *
     * @return 새로 시작했으면 true, 이미 돌고 있으면 false
     */
    public boolean start() {
        lastStopReason = null;
        return job.start(() -> {
            try {
                lastStopReason = runPendingJobs();
            } catch (RuntimeException e) {
                log.error("수집 실행기가 예상하지 못한 오류로 멈췄습니다", e);
                lastStopReason = "예상하지 못한 오류: " + e.getClass().getSimpleName();
            }
        });
    }

    /** 지금 하는 작업까지만 하고 멈추게 한다. */
    public void requestStop() {
        job.requestStop();
    }

    public boolean isRunning() {
        return job.isRunning();
    }

    public String lastStopReason() {
        return lastStopReason;
    }

    /**
     * 대기 작업이 없어질 때까지 실행한다. 부른 스레드에서 끝날 때까지 돈다.
     *
     * @return 멈춘 이유
     */
    String runPendingJobs() {
        int reset = jobStore.resetRunning();
        if (reset > 0) {
            log.info("실행 중으로 남아 있던 작업 {}개를 대기로 되돌렸습니다", reset);
        }
        int done = 0;
        while (true) {
            if (job.stopRequested()) {
                return "중지 요청으로 멈춤 (이번 실행에서 " + done + "개 처리)";
            }
            Optional<Job> next = jobStore.findNextPending();
            if (next.isEmpty()) {
                return "대기 작업 없음 (이번 실행에서 " + done + "개 처리)";
            }
            Job collectionJob = next.get();
            jobStore.markRunning(collectionJob.id());
            try {
                int itemCount = runWithRetry(collectionJob);
                jobStore.markSucceeded(collectionJob.id(), itemCount);
            } catch (MolitDailyLimitExceededException e) {
                jobStore.markPending(collectionJob.id());
                log.warn("하루 호출 한도에 걸려 멈춥니다 ({} {} {})",
                        collectionJob.source(), collectionJob.sigunguCode(), collectionJob.dealYearMonth());
                return "하루 호출 한도 초과로 멈춤 (이번 실행에서 " + done + "개 처리)";
            } catch (RuntimeException e) {
                log.warn("수집 작업 실패 ({} {} {}): {}",
                        collectionJob.source(), collectionJob.sigunguCode(), collectionJob.dealYearMonth(), e.getMessage());
                jobStore.markFailed(collectionJob.id(), messageOf(e));
            }
            done++;
            if (done % 100 == 0) {
                log.info("수집 작업 {}개 처리 (방금: {} {} {})",
                        done, collectionJob.source(), collectionJob.sigunguCode(), collectionJob.dealYearMonth());
            }
            if (!SingleRun.sleep(JOB_INTERVAL_MILLIS)) {
                return "실행 스레드가 중단되어 멈춤 (이번 실행에서 " + done + "개 처리)";
            }
        }
    }

    private int runWithRetry(Job collectionJob) {
        TradeSource source = TradeSource.valueOf(collectionJob.source());
        RuntimeException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                tradeCollectService.collect(source, collectionJob.sigunguCode(), collectionJob.dealYearMonth());
                return tradeApplyService.apply(source, collectionJob.sigunguCode(), collectionJob.dealYearMonth())
                        .tradeCount();
            } catch (MolitDailyLimitExceededException e) {
                throw e; // 다시 해도 소용없다
            } catch (RuntimeException e) {
                last = e;
                if (attempt < MAX_ATTEMPTS && !SingleRun.sleep(RETRY_WAIT_MILLIS * (1L << (attempt - 1)))) {
                    break;
                }
            }
        }
        throw last;
    }

    private static String messageOf(RuntimeException e) {
        String message = e.getClass().getSimpleName() + ": " + e.getMessage();
        return message.length() > ERROR_MESSAGE_MAX_LENGTH ? message.substring(0, ERROR_MESSAGE_MAX_LENGTH) : message;
    }

    @PreDestroy
    void shutdown() {
        job.shutdown();
    }
}
