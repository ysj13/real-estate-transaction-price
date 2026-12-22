package com.realestate.transaction.controller;

import com.realestate.transaction.kapt.KaptLinker;
import com.realestate.transaction.kapt.KaptRunner;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * K-apt 단지 적재를 수동으로 실행하는 관리용 API.
 * 인증이 없다. 지금은 개발 PC 에서만 쓰며, 외부에 열기 전에 반드시 막아야 한다.
 */
@RestController
@RequestMapping("/api/admin/kapt")
@RequiredArgsConstructor
public class KaptAdminController {

    private final KaptRunner runner;
    private final KaptLinker linker;

    public record StartResponse(boolean started) {
    }

    public record StatusResponse(boolean running, int unchecked, KaptRunner.Progress progress) {
    }

    /** 단지 목록과 단지 정보를 받고 건물과 연결한다. 이미 돌고 있으면 started 가 false 다. */
    @PostMapping("/run")
    public StartResponse run() {
        return new StartResponse(runner.start());
    }

    /** 지금 하는 단지까지만 받고, 받은 것으로 건물과 연결한 뒤 멈춘다. */
    @PostMapping("/stop")
    public void stop() {
        runner.requestStop();
    }

    /** unchecked 는 아직 기본정보를 불러 보지 않은 단지 수, progress 는 마지막(또는 지금) 실행의 진행 상황이다. */
    @GetMapping("/status")
    public StatusResponse status() {
        return new StatusResponse(runner.isRunning(), runner.countUnchecked(), runner.progress());
    }

    /** 새로 받지 않고, 받아 둔 K-apt 단지를 건물과 연결하고 빈 항목을 채우기만 한다. */
    @PostMapping("/link")
    public KaptLinker.Result link() {
        return linker.link();
    }
}
