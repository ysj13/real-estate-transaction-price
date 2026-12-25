package com.realestate.transaction.controller;

import com.realestate.transaction.collection.CollectionJobStore.FailedJob;
import com.realestate.transaction.collection.CollectionRunner;
import com.realestate.transaction.collection.TradeKind;
import com.realestate.transaction.collection.TradeReapplyRunner;
import com.realestate.transaction.domain.HousingType;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 수집을 수동으로 실행하는 관리용 API.
 * 인증이 없다. 지금은 개발 PC 에서만 쓰며, 외부에 열기 전에 반드시 막아야 한다.
 */
@RestController
@RequestMapping("/api/admin/collection")
@RequiredArgsConstructor
public class CollectionAdminController {

    private final CollectionRunner collectionRunner;
    private final TradeReapplyRunner tradeReapplyRunner;

    public record EnqueueResponse(int enqueued) {
    }

    public record StartResponse(boolean started) {
    }

    public record RetryResponse(int retried) {
    }

    public record StatusResponse(boolean running, String lastStopReason,
                                 Map<String, Map<String, Integer>> jobCounts,
                                 List<FailedJob> failedJobs) {
    }

    public record ReapplyStatusResponse(boolean running, TradeReapplyRunner.Progress progress) {
    }

    /**
     * 한 거래 종류, 한 주거 형태의 계약월 범위(양 끝 포함) 작업을 대기로 만든다.
     * 예: POST /api/admin/collection/jobs?tradeKind=RENT&housingType=OFFI&from=202201&to=202612
     * 받지 않는 거래이거나 시작 월이 끝 월보다 늦으면 400.
     */
    @PostMapping("/jobs")
    public EnqueueResponse enqueue(@RequestParam TradeKind tradeKind,
                                   @RequestParam HousingType housingType,
                                   @RequestParam @DateTimeFormat(pattern = "yyyyMM") YearMonth from,
                                   @RequestParam @DateTimeFormat(pattern = "yyyyMM") YearMonth to) {
        try {
            return new EnqueueResponse(collectionRunner.enqueue(tradeKind, housingType, from, to));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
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
        return new RetryResponse(collectionRunner.retryFailed());
    }

    @GetMapping("/status")
    public StatusResponse status() {
        return new StatusResponse(
                collectionRunner.isRunning(),
                collectionRunner.lastStopReason(),
                collectionRunner.jobCounts(),
                collectionRunner.failedJobs(50));
    }

    /**
     * 이미 받아 둔 원본 전부를 API 를 부르지 않고 거래 테이블에 다시 반영한다. 건물을 다시 적재한 뒤에 돌린다.
     * 이미 돌고 있으면 started 가 false 다. 수집 실행(/run)이 도는 중에 돌려도 거래가 겹쳐 들어가지 않는다
     * (같은 묶음의 반영은 한 번에 하나씩만 한다).
     */
    @PostMapping("/reapply")
    public StartResponse reapply() {
        return new StartResponse(tradeReapplyRunner.start());
    }

    /** 지금 하는 묶음(시군구 + 계약월)까지만 하고 멈춘다. 그 앞의 묶음은 반영된 채로 남는다. */
    @PostMapping("/reapply/stop")
    public void stopReapply() {
        tradeReapplyRunner.requestStop();
    }

    @GetMapping("/reapply/status")
    public ReapplyStatusResponse reapplyStatus() {
        return new ReapplyStatusResponse(tradeReapplyRunner.isRunning(), tradeReapplyRunner.progress());
    }
}
