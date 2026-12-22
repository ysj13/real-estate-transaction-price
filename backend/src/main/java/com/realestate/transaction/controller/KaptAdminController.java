package com.realestate.transaction.controller;

import com.realestate.transaction.kapt.KaptFileLoader;
import com.realestate.transaction.kapt.KaptLinker;
import com.realestate.transaction.kapt.KaptRunner;
import jakarta.validation.constraints.NotBlank;
import java.nio.file.Path;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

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
    private final KaptFileLoader fileLoader;

    public record StartResponse(boolean started) {
    }

    public record FileLoadResponse(KaptFileLoader.Result file, KaptLinker.Result link) {
    }

    public record StatusResponse(boolean running, KaptRunner.Progress progress) {
    }

    /** 건물이 있는 시군구의 단지 목록을 받는다. 새 지역을 넣었을 때 파일을 넣기 전에 한 번 돌린다. 이미 돌고 있으면 started 가 false 다. */
    @PostMapping("/list/run")
    public StartResponse run() {
        return new StartResponse(runner.start());
    }

    @PostMapping("/list/stop")
    public void stop() {
        runner.requestStop();
    }

    @GetMapping("/list/status")
    public StatusResponse status() {
        return new StatusResponse(runner.isRunning(), runner.progress());
    }

    /**
     * K-apt 자료실의 "단지 기본정보" 엑셀 파일을 넣고, 건물과 연결한 뒤 건물 기본정보를 다시 계산한다. 몇십 초 걸린다.
     * 목록으로 받아 둔 단지만 채운다. 파일이 없거나 형식이 다르면 400.
     *
     * @param path 서버에서 본 파일 경로. 예: C:/data/kapt/20261218_단지_기본정보.xlsx
     */
    @PostMapping("/file/load")
    public FileLoadResponse loadFile(@RequestParam @NotBlank String path) {
        try {
            KaptFileLoader.Result file = fileLoader.load(Path.of(path));
            return new FileLoadResponse(file, linker.link());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
