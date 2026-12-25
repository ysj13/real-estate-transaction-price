package com.realestate.transaction.collection;

import com.realestate.transaction.collection.TradeApplyService.ApplyResult;
import com.realestate.transaction.job.SingleRun;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 이미 받아 둔 원본(raw.api_response)을 API 를 부르지 않고 거래 테이블에 다시 반영한다.
 * 건물을 다시 적재하면 필지에 있는 건물이 바뀌므로, 거래를 새 건물에 다시 붙일 때 돌린다.
 * <ul>
 *   <li>원본에 있는 모든 묶음(API + 시군구 + 계약월)을 차례로 반영한다. 묶음 하나가 한 트랜잭션이다.</li>
 *   <li>한 번에 하나만 돈다. 도는 중에 다시 시작을 요청하면 무시한다.</li>
 *   <li>한 묶음이 실패하면 거기서 멈춘다. 그 앞의 묶음은 이미 반영되어 있고, 다시 돌리면 처음부터 다시 반영한다
 *       (여러 번 반영해도 결과가 같다).</li>
 * </ul>
 * 수집 실행기({@link CollectionRunner})가 도는 중에 돌려도 거래가 겹쳐 들어가지 않는다.
 * 같은 묶음의 반영은 {@link TradeApplyService} 가 묶음 단위 잠금으로 한 번에 하나씩만 하게 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TradeReapplyRunner {

    private static final int LOG_EVERY_BATCHES = 100;
    private static final int ERROR_MESSAGE_MAX_LENGTH = 1_000;

    private final RawStore rawStore;
    private final TradeApplyService tradeApplyService;

    private final SingleRun job = new SingleRun("trade-reapply-runner");
    private volatile Progress progress = new Progress(0, 0, 0, 0, null);

    /**
     * 마지막(또는 지금) 실행의 진행 상황.
     *
     * @param totalBatches 원본에 있는 묶음(API + 시군구 + 계약월) 수
     * @param doneBatches  반영을 끝낸 묶음 수
     * @param tradeCount    반영한 거래 건수
     * @param linkedCount  그 가운데 건물에 붙은 거래 건수
     * @param stopReason   멈춘 이유. 오류로 멈췄으면 어느 묶음에서 왜 멈췄는지. 도는 중이면 null
     */
    public record Progress(int totalBatches, int doneBatches, long tradeCount, long linkedCount, String stopReason) {

        /** 묶음 하나를 반영한 결과를 더한다. */
        Progress plus(ApplyResult result) {
            return new Progress(totalBatches, doneBatches + 1, tradeCount + result.tradeCount(),
                    linkedCount + result.linkedCount(), null);
        }

        /** 멈춘 이유만 바꾼다. */
        Progress withStopReason(String reason) {
            return new Progress(totalBatches, doneBatches, tradeCount, linkedCount, reason);
        }
    }

    /**
     * 다시 반영하기를 뒤에서 시작한다.
     *
     * @return 새로 시작했으면 true, 이미 돌고 있으면 false
     */
    public boolean start() {
        return job.start(() -> {
            try {
                run();
            } catch (RuntimeException e) {
                log.error("거래 다시 반영이 예상하지 못한 오류로 멈췄습니다", e);
                progress = progress.withStopReason("예상하지 못한 오류: " + e.getClass().getSimpleName());
            }
        });
    }

    /** 지금 하는 묶음까지만 하고 멈추게 한다. */
    public void requestStop() {
        job.requestStop();
    }

    public boolean isRunning() {
        return job.isRunning();
    }

    public Progress progress() {
        return progress;
    }

    /** 원본에 있는 모든 묶음을 차례로 반영한다. 부른 스레드에서 끝날 때까지 돈다. */
    void run() {
        progress = new Progress(0, 0, 0, 0, null);
        List<Batch> batches = new ArrayList<>();
        for (TradeSource source : TradeSource.values()) {
            for (String requestKey : rawStore.findRequestKeys(source.name())) {
                batches.add(new Batch(source, requestKey));
            }
        }
        progress = new Progress(batches.size(), 0, 0, 0, null);
        log.info("거래 다시 반영 시작: 묶음 {}개", progress.totalBatches());

        for (Batch batch : batches) {
            if (job.stopRequested()) {
                progress = progress.withStopReason("중지 요청으로 멈춤");
                log.info("거래 다시 반영을 중지 요청으로 멈춥니다 ({}개 가운데 {}개 반영)",
                        progress.totalBatches(), progress.doneBatches());
                return;
            }
            try {
                progress = progress.plus(apply(batch));
            } catch (RuntimeException e) {
                log.error("거래 다시 반영이 묶음 {} 에서 실패해 멈춥니다", batch, e);
                progress = progress.withStopReason("묶음 " + batch + " 에서 오류로 멈춤: " + messageOf(e));
                return;
            }
            if (progress.doneBatches() % LOG_EVERY_BATCHES == 0) {
                log.info("거래 다시 반영 {}/{} 묶음 (방금: {}, 거래 {}건 가운데 {}건이 건물에 붙음)",
                        progress.doneBatches(), progress.totalBatches(), batch,
                        progress.tradeCount(), progress.linkedCount());
            }
        }
        progress = progress.withStopReason("끝까지 처리함");
        log.info("거래 다시 반영 끝: 묶음 {}개, 거래 {}건 가운데 {}건이 건물에 붙음",
                progress.doneBatches(), progress.tradeCount(), progress.linkedCount());
    }

    /**
     * 다시 반영할 묶음 하나.
     *
     * @param requestKey 원본의 조회 조건. 시군구코드-계약년월 (예: 11680-202610)
     */
    private record Batch(TradeSource source, String requestKey) {

        @Override
        public String toString() {
            return source + " " + requestKey;
        }
    }

    private ApplyResult apply(Batch batch) {
        String[] parts = TradeCollectService.splitRequestKey(batch.requestKey());
        return tradeApplyService.apply(batch.source(), parts[0], parts[1]);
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
