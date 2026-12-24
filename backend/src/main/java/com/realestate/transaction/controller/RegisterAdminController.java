package com.realestate.transaction.controller;

import com.realestate.transaction.register.RegisterSourceLoader;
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
 * 건축물대장 파일을 대장 원본 테이블(register_*)에 넣는 일을 수동으로 실행하는 관리용 API.
 * 인증이 없다. 지금은 개발 PC 에서만 쓰며, 외부에 열기 전에 반드시 막아야 한다.
 */
@RestController
@RequestMapping("/api/admin/register")
@RequiredArgsConstructor
public class RegisterAdminController {

    private final RegisterSourceLoader sourceLoader;

    public record StartResponse(boolean started) {
    }

    public record SourceStatusResponse(boolean running, RegisterSourceLoader.Progress progress) {
    }

    /**
     * 폴더의 대장 파일 네 개(총괄표제부·표제부·전유공용면적·부속지번)를 받은 그대로 register_* 테이블에 넣는다.
     * 수집 대상 시군구의 주거 필지만 넣고, 그 시군구의 줄은 지우고 다시 넣는다. building 은 건드리지 않는다.
     * 전유공용면적이 커서 10분 넘게 걸린다. 이미 돌고 있으면 started 가 false 다. 폴더에 파일이 없으면 400.
     *
     * @param directory 서버에서 본 폴더 경로. 예: C:/data/building-register/2026-11
     */
    @PostMapping("/source/load")
    public StartResponse loadSource(@RequestParam @NotBlank String directory) {
        try {
            return new StartResponse(sourceLoader.start(Path.of(directory)));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** 파일을 읽는 중이면 거기서 멈춘다. 한 트랜잭션이라 멈추면 아무것도 바뀌지 않는다. */
    @PostMapping("/source/stop")
    public void stopSource() {
        sourceLoader.requestStop();
    }

    @GetMapping("/source/status")
    public SourceStatusResponse sourceStatus() {
        return new SourceStatusResponse(sourceLoader.isRunning(), sourceLoader.progress());
    }
}
