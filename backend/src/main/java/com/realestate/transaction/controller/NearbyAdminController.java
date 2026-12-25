package com.realestate.transaction.controller;

import com.realestate.transaction.nearby.SubwayStationLoader;
import jakarta.validation.constraints.NotBlank;
import java.nio.file.Path;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 건물 주변 정보(지하철역)의 자료 파일을 넣는 관리용 API.
 * 인증이 없다. 지금은 개발 PC 에서만 쓰며, 외부에 열기 전에 반드시 막아야 한다.
 */
@RestController
@RequestMapping("/api/admin/nearby")
@RequiredArgsConstructor
public class NearbyAdminController {

    private final SubwayStationLoader subwayStationLoader;

    /**
     * 지하철역 파일(전국도시철도역사정보표준데이터, xlsx)을 subway_station 에 넣는다. 있던 줄은 모두 지우고 다시 넣는다.
     * 천 줄 남짓이라 바로 끝나고, 넣은 줄 수(count)와 그중 좌표 없이 넣은 줄 수(withoutCoordinates)를 돌려준다. 파일이 없거나 다른 파일이면 400.
     *
     * @param file 서버에서 본 파일 경로. 예: C:/data/subway-station/stations.xlsx
     */
    @PostMapping("/subway-stations/load")
    public SubwayStationLoader.Result loadSubwayStations(@RequestParam @NotBlank String file) {
        try {
            return subwayStationLoader.load(Path.of(file));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
