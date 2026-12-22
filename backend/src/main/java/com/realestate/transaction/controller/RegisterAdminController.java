package com.realestate.transaction.controller;

import com.realestate.transaction.register.AreaTypeLoader;
import com.realestate.transaction.register.AttachedJibunLoader;
import com.realestate.transaction.register.BuildingRegisterLoader;
import com.realestate.transaction.register.BuildingRegisterLoader.Progress;
import com.realestate.transaction.register.DongHouseholdFiller;
import com.realestate.transaction.register.HouseholdReconciler;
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
 * 건축물대장 파일 적재를 수동으로 실행하는 관리용 API.
 * 인증이 없다. 지금은 개발 PC 에서만 쓰며, 외부에 열기 전에 반드시 막아야 한다.
 */
@RestController
@RequestMapping("/api/admin/register")
@RequiredArgsConstructor
public class RegisterAdminController {

    private final BuildingRegisterLoader registerLoader;
    private final AreaTypeLoader areaTypeLoader;
    private final AttachedJibunLoader attachedJibunLoader;
    private final HouseholdReconciler householdReconciler;
    private final DongHouseholdFiller dongHouseholdFiller;

    public record StartResponse(boolean started) {
    }

    public record StatusResponse(boolean running, Progress progress) {
    }

    public record AreaTypeStatusResponse(boolean running, AreaTypeLoader.Progress progress) {
    }

    public record AttachedJibunStatusResponse(boolean running, AttachedJibunLoader.Progress progress) {
    }

    /**
     * 폴더의 총괄표제부(recap-title.zip)·표제부(title.zip)로 단지 기본정보를 채운다.
     * 이미 돌고 있으면 started 가 false 다. 폴더에 파일이 없으면 400.
     *
     * @param directory 서버에서 본 폴더 경로. 예: C:/data/building-register/2026-11
     */
    @PostMapping("/load")
    public StartResponse load(@RequestParam @NotBlank String directory) {
        try {
            return new StartResponse(registerLoader.start(Path.of(directory)));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** 파일을 읽는 중이면 거기서 멈춘다. 읽기가 끝나야 넣기 시작하므로 그 전에 멈추면 아무것도 바뀌지 않는다. */
    @PostMapping("/stop")
    public void stop() {
        registerLoader.requestStop();
    }

    @GetMapping("/status")
    public StatusResponse status() {
        return new StatusResponse(registerLoader.isRunning(), registerLoader.progress());
    }

    /**
     * 폴더의 전유공용면적(exclusive-area.zip)으로 단지의 평형별 세대수와 공급면적을 채운다.
     * 파일이 커서 몇 분 걸린다. 이미 돌고 있으면 started 가 false 다. 폴더에 파일이 없으면 400.
     */
    @PostMapping("/area-types/load")
    public StartResponse loadAreaTypes(@RequestParam @NotBlank String directory) {
        try {
            return new StartResponse(areaTypeLoader.start(Path.of(directory)));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** 파일을 읽는 중이면 거기서 멈춘다. 읽기가 끝나야 넣기 시작하므로 그 전에 멈추면 아무것도 바뀌지 않는다. */
    @PostMapping("/area-types/stop")
    public void stopAreaTypes() {
        areaTypeLoader.requestStop();
    }

    @GetMapping("/area-types/status")
    public AreaTypeStatusResponse areaTypeStatus() {
        return new AreaTypeStatusResponse(areaTypeLoader.isRunning(), areaTypeLoader.progress());
    }

    /**
     * 폴더의 부속지번(attached-jibun.zip)으로 단지의 나머지 필지를 building_parcel 에 넣는다.
     * 필지 경계를 받아 단지 경계로 합치는 일은 /api/admin/boundary/parcels/run 이 한다.
     * 이미 돌고 있으면 started 가 false 다. 폴더에 파일이 없으면 400.
     */
    @PostMapping("/attached-jibun/load")
    public StartResponse loadAttachedJibun(@RequestParam @NotBlank String directory) {
        try {
            return new StartResponse(attachedJibunLoader.start(Path.of(directory)));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** 파일을 읽는 중이면 거기서 멈춘다. 읽기가 끝나야 넣기 시작하므로 그 전에 멈추면 아무것도 바뀌지 않는다. */
    @PostMapping("/attached-jibun/stop")
    public void stopAttachedJibun() {
        attachedJibunLoader.requestStop();
    }

    @GetMapping("/attached-jibun/status")
    public AttachedJibunStatusResponse attachedJibunStatus() {
        return new AttachedJibunStatusResponse(attachedJibunLoader.isRunning(), attachedJibunLoader.progress());
    }

    /**
     * 단지 세대수를 평형별 세대수 합과 맞춘다. 표제부·전유공용면적 적재가 끝날 때 저절로 돌지만 따로 돌릴 수도 있다.
     */
    @PostMapping("/households/reconcile")
    public HouseholdReconciler.Result reconcileHouseholds() {
        return householdReconciler.reconcile();
    }

    /**
     * 한 필지를 여러 단지가 같이 쓸 때, 폴더의 표제부(title.zip) 동별 세대수를 단지별로 나눠 세대수를 채운다.
     * 정확히 나눠지는 필지만 채운다. 파일을 다 읽을 때까지(1~2분) 응답하지 않는다. 폴더에 파일이 없으면 400.
     */
    @PostMapping("/households/fill-by-dong")
    public DongHouseholdFiller.Result fillHouseholdsByDong(@RequestParam @NotBlank String directory) {
        try {
            return dongHouseholdFiller.fill(Path.of(directory));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
