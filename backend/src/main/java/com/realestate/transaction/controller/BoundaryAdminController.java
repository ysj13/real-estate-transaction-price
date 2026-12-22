package com.realestate.transaction.controller;

import com.realestate.transaction.geocode.ParcelBoundaryRunner;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 단지 경계 수집을 수동으로 실행하는 관리용 API.
 * 인증이 없다. 지금은 개발 PC 에서만 쓰며, 외부에 열기 전에 반드시 막아야 한다.
 */
@RestController
@RequestMapping("/api/admin/boundary")
@RequiredArgsConstructor
public class BoundaryAdminController {

    private final ParcelBoundaryRunner runner;

    public record StartResponse(boolean started) {
    }

    public record StatusResponse(boolean running, int unchecked, ParcelBoundaryRunner.Progress progress) {
    }

    /**
     * 아직 받지 않은 필지 경계를 받고 단지 경계를 다시 만든다. 부속지번까지 넣으려면 부속지번 적재를 먼저 한다.
     * 이미 돌고 있으면 started 가 false 다.
     */
    @PostMapping("/run")
    public StartResponse run() {
        return new StartResponse(runner.start());
    }

    /** 지금 하는 필지까지만 받고, 받은 것으로 단지 경계를 합친 뒤 멈춘다. */
    @PostMapping("/stop")
    public void stop() {
        runner.requestStop();
    }

    /** unchecked 는 아직 찾아보지 않은 필지 수, progress 는 마지막(또는 지금) 실행의 진행 상황이다. */
    @GetMapping("/status")
    public StatusResponse status() {
        return new StatusResponse(runner.isRunning(), runner.countUnchecked(), runner.progress());
    }
}
