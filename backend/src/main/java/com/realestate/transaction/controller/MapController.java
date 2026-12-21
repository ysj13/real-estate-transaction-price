package com.realestate.transaction.controller;

import com.realestate.transaction.dto.BuildingBoundaryResponse;
import com.realestate.transaction.dto.MapMarkerResponse;
import com.realestate.transaction.dto.RegionBoundaryResponse;
import com.realestate.transaction.dto.RegionSummaryResponse;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.service.BuildingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/map")
@RequiredArgsConstructor
public class MapController {

    /** 마커 조회 범위의 위도 차·경도 차 상한(도). 0.3도는 약 30km 로, 단지를 보여 주는 배율의 화면보다 넉넉하다. */
    private static final BigDecimal MAX_SPAN = new BigDecimal("0.3");

    private final BuildingService buildingService;

    /**
     * 지도에 찍을 단지 마커 목록. 화면의 남서(sw)·북동(ne) 꼭짓점으로 범위를 받는다. 좌표가 없는 단지는 빠진다.
     * 값이 빠졌거나 숫자가 아니거나, 꼭짓점 위치가 뒤바뀌었거나, 범위가 MAX_SPAN 보다 넓으면 400.
     */
    @GetMapping("/markers")
    public List<MapMarkerResponse> getMarkers(
            @RequestParam("swLat") BigDecimal southLatitude,
            @RequestParam("swLng") BigDecimal westLongitude,
            @RequestParam("neLat") BigDecimal northLatitude,
            @RequestParam("neLng") BigDecimal eastLongitude) {
        if (southLatitude.compareTo(northLatitude) > 0 || westLongitude.compareTo(eastLongitude) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "남서 꼭짓점이 북동 꼭짓점보다 위나 오른쪽에 있습니다");
        }
        if (northLatitude.subtract(southLatitude).compareTo(MAX_SPAN) > 0
                || eastLongitude.subtract(westLongitude).compareTo(MAX_SPAN) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "조회 범위가 너무 넓습니다");
        }
        return buildingService.findMapMarkers(southLatitude, westLongitude, northLatitude, eastLongitude);
    }

    /** 넓은 배율에서 단지 대신 찍는 지역 요약. unit 은 SIDO, SIGUNGU, DONG 중 하나이고 그 단위의 지역을 전부 돌려준다. */
    @GetMapping("/region-summaries")
    public List<RegionSummaryResponse> getRegionSummaries(@RequestParam("unit") RegionUnit unit) {
        return buildingService.findRegionSummaries(unit);
    }

    /** 누른 지역을 선으로 강조할 때 쓰는 경계. 지금은 강남구와 그 법정동. */
    @GetMapping("/regions")
    public List<RegionBoundaryResponse> getRegionBoundaries() {
        return buildingService.findRegionBoundaries();
    }

    /** 누른 단지를 선으로 강조할 때 쓰는 경계. 경계가 없으면 boundary 가 null. */
    @GetMapping("/buildings/{id}/boundary")
    public BuildingBoundaryResponse getBuildingBoundary(@PathVariable Long id) {
        return buildingService.findBuildingBoundary(id);
    }
}
