package com.realestate.transaction.controller;

import com.realestate.transaction.collection.CollectionJobStore;
import com.realestate.transaction.collection.CollectionJobStore.FailedJob;
import com.realestate.transaction.collection.CollectionRunner;
import com.realestate.transaction.collection.TradeCollectService;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 수집을 수동으로 실행하는 관리용 API.
 * 인증이 없다. 지금은 개발 PC 에서만 쓰며, 외부에 열기 전에 반드시 막아야 한다.
 */
@RestController
@RequestMapping("/api/admin/collection")
@RequiredArgsConstructor
public class CollectionAdminController {

    private final CollectionRunner collectionRunner;
    private final CollectionJobStore jobStore;

    public record EnqueueResponse(int enqueued) {
    }

    public record StartResponse(boolean started) {
    }

    public record RetryResponse(int retried) {
    }

    public record StatusResponse(boolean running, String lastStopReason, Map<String, Integer> jobCounts,
                                 List<FailedJob> failedJobs) {
    }

    /** 계약월 범위(양 끝 포함)의 작업을 대기로 만든다. 예: POST /api/admin/collection/jobs?from=202201&to=202612 */
    @PostMapping("/jobs")
    public EnqueueResponse enqueue(@RequestParam @DateTimeFormat(pattern = "yyyyMM") YearMonth from,
                                   @RequestParam @DateTimeFormat(pattern = "yyyyMM") YearMonth to) {
        return new EnqueueResponse(collectionRunner.enqueue(from, to));
    }

    /** 대기 작업 실행을 시작한다. 이미 돌고 있으면 started 가 false 다. */
    @PostMapping("/run")
    public StartResponse run() {
        return new StartResponse(collectionRunner.start());
    }

    /** 지금 하는 작업까지만 하고 멈춘다. */
    @PostMapping("/stop")
    public void stop() {
        collectionRunner.requestStop();
    }

    /** 실패한 작업을 다시 대기로 돌린다. 실행은 /run 으로 따로 시작한다. */
    @PostMapping("/retry-failed")
    public RetryResponse retryFailed() {
        return new RetryResponse(jobStore.retryFailed(TradeCollectService.SOURCE));
    }

    @GetMapping("/status")
    public StatusResponse status() {
        return new StatusResponse(
                collectionRunner.isRunning(),
                collectionRunner.lastStopReason(),
                jobStore.countByStatus(TradeCollectService.SOURCE),
                jobStore.findFailed(TradeCollectService.SOURCE, 50));
    }
}
