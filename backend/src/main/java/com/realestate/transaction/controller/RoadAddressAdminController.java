package com.realestate.transaction.controller;

import com.realestate.transaction.roadaddress.RoadAddressBuildingLoader;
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
 * 도로명주소 자료 파일을 넣는 관리용 API.
 * 인증이 없다. 지금은 개발 PC 에서만 쓰며, 외부에 열기 전에 반드시 막아야 한다.
 */
@RestController
@RequestMapping("/api/admin/road-address")
@RequiredArgsConstructor
public class RoadAddressAdminController {

    private final RoadAddressBuildingLoader roadAddressBuildingLoader;

    /**
     * 건물DB 전체분 파일(zip)을 road_address_building 에 넣는다. 수집 대상 시군구의 줄만 넣고 있던 줄은 지우고 다시 넣는다.
     * 30초쯤 걸리고, 읽은 건물 파일 수(files)와 넣은 줄 수(count)를 돌려준다. 파일이 없거나 다른 파일이면 400.
     *
     * @param file 서버에서 본 파일 경로. 예: C:/data/juso/building_db_202611.zip
     */
    @PostMapping("/buildings/load")
    public RoadAddressBuildingLoader.Result loadBuildings(@RequestParam @NotBlank String file) {
        try {
            return roadAddressBuildingLoader.load(Path.of(file));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
