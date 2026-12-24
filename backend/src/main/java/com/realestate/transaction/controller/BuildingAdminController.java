package com.realestate.transaction.controller;

import com.realestate.transaction.building.BuildingLoader;
import com.realestate.transaction.building.ParcelShapeLoader;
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
 * 건물 적재를 수동으로 실행하는 관리용 API. 대장 원본(register_*)을 먼저 넣은 뒤에 쓴다 (/api/admin/register/source/load).
 * 인증이 없다. 지금은 개발 PC 에서만 쓰며, 외부에 열기 전에 반드시 막아야 한다.
 */
@RestController
@RequestMapping("/api/admin/building")
@RequiredArgsConstructor
public class BuildingAdminController {

    private final BuildingLoader buildingLoader;
    private final ParcelShapeLoader parcelShapeLoader;

    public record StartResponse(boolean started) {
    }

    public record StatusResponse(boolean running, BuildingLoader.Progress progress) {
    }

    public record ShapeStatusResponse(boolean running, ParcelShapeLoader.Progress progress) {
    }

    /**
     * 대장 원본으로 수집 대상 시군구의 건물·필지·평형을 다시 만든다. 건물 번호는 주거 형태와 대표 필지가 같으면 그대로다.
     * 폴더의 공동주택가격정보 파일(AL_D167_*.zip)은 같은 단지의 필지를 한 건물로 묶는 데 쓴다.
     * 몇 분 걸린다. 이미 돌고 있으면 started 가 false 다. 폴더에 파일이 없으면 400.
     * 끝난 뒤에는 좌표·경계(/shapes/load)를 다시 채우고 거래를 다시 반영해야 한다 (/api/admin/collection/reapply).
     *
     * @param directory 서버에서 본 폴더 경로. 예: C:/data/vworld
     */
    @PostMapping("/load")
    public StartResponse load(@RequestParam @NotBlank String directory) {
        try {
            return new StartResponse(buildingLoader.start(Path.of(directory)));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** 파일을 읽는 중이면 거기서 멈춘다. 한 트랜잭션이라 멈추면 아무것도 바뀌지 않는다. */
    @PostMapping("/stop")
    public void stop() {
        buildingLoader.requestStop();
    }

    @GetMapping("/status")
    public StatusResponse status() {
        return new StatusResponse(buildingLoader.isRunning(), buildingLoader.progress());
    }

    /**
     * 폴더의 연속지적도형정보 파일(AL_D002_*.zip)로 건물의 좌표와 경계를 채운다.
     * 모든 필지가 폴더에 있는 시도에 속한 건물만 고친다. 그 건물은 좌표와 경계를 비우고 다시 채우므로 파일에서 도형이 사라진 건물은 비워진다.
     * 필지가 여러 시도에 걸친 건물은 그 시도의 파일을 한 폴더에 같이 두어야 채워진다.
     * 파일이 커서 몇 분 걸린다. 이미 돌고 있으면 started 가 false 다. 폴더에 파일이 없으면 400.
     *
     * @param directory 서버에서 본 폴더 경로. 예: C:/data/vworld
     */
    @PostMapping("/shapes/load")
    public StartResponse loadShapes(@RequestParam @NotBlank String directory) {
        try {
            return new StartResponse(parcelShapeLoader.start(Path.of(directory)));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** 파일을 읽는 중이면 거기서 멈춘다. 한 트랜잭션이라 멈추면 아무것도 바뀌지 않는다. */
    @PostMapping("/shapes/stop")
    public void stopShapes() {
        parcelShapeLoader.requestStop();
    }

    @GetMapping("/shapes/status")
    public ShapeStatusResponse shapeStatus() {
        return new ShapeStatusResponse(parcelShapeLoader.isRunning(), parcelShapeLoader.progress());
    }
}
