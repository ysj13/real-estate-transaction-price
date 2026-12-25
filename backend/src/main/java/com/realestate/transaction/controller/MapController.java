package com.realestate.transaction.controller;

import com.realestate.transaction.domain.DealKind;
import com.realestate.transaction.domain.HousingType;
import com.realestate.transaction.dto.BuildingBoundaryResponse;
import com.realestate.transaction.dto.MapMarkerResponse;
import com.realestate.transaction.dto.RegionSummaryResponse;
import com.realestate.transaction.dto.RegionUnit;
import com.realestate.transaction.service.BuildingService;
import com.realestate.transaction.service.RegionSummaryService;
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
import java.util.Set;

@RestController
@RequestMapping("/api/map")
@RequiredArgsConstructor
public class MapController {

    /** 마커 조회 범위의 위도 차·경도 차 상한(도). 0.3도는 약 30km 로, 건물을 보여 주는 배율의 화면보다 넉넉하다. */
    private static final BigDecimal MAX_SPAN = new BigDecimal("0.3");

    private final BuildingService buildingService;
    private final RegionSummaryService regionSummaryService;

    /**
     * 지도에 찍을 건물 마커 목록. 화면의 남서(sw)·북동(ne) 꼭짓점으로 범위를 받고, housingTypes 의 건물만 돌려준다.
     * housingTypes 는 쉼표로 이어 여러 개를 받는다 (예: APT,OFFI). 좌표가 없는 건물은 빠진다.
     * 건물마다 붙는 가격은 dealKind 의 거래로 낸다 (SALE 매매, JEONSE 전세).
     * 값이 빠졌거나 숫자가 아니거나, 꼭짓점 위치가 뒤바뀌었거나, 범위가 MAX_SPAN 보다 넓거나, 없는 주거 형태면 400.
     */
    @GetMapping("/markers")
    public List<MapMarkerResponse> getMarkers(
            @RequestParam("swLat") BigDecimal southLatitude,
            @RequestParam("swLng") BigDecimal westLongitude,
            @RequestParam("neLat") BigDecimal northLatitude,
            @RequestParam("neLng") BigDecimal eastLongitude,
            @RequestParam(defaultValue = "APT") Set<HousingType> housingTypes,
            @RequestParam(defaultValue = "SALE") DealKind dealKind) {
        if (southLatitude.compareTo(northLatitude) > 0 || westLongitude.compareTo(eastLongitude) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "남서 꼭짓점이 북동 꼭짓점보다 위나 오른쪽에 있습니다");
        }
        if (northLatitude.subtract(southLatitude).compareTo(MAX_SPAN) > 0
                || eastLongitude.subtract(westLongitude).compareTo(MAX_SPAN) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "조회 범위가 너무 넓습니다");
        }
        return buildingService.findMapMarkers(southLatitude, westLongitude, northLatitude, eastLongitude, housingTypes, dealKind);
    }

    /**
     * 넓은 배율에서 건물 대신 찍는 지역 요약. unit 은 SIDO, SIGUNGU, DONG 중 하나이고,
     * housingTypes 의 건물이 있는 그 단위의 지역을 전부 돌려준다. 가격은 dealKind 의 거래로 낸다.
     */
    @GetMapping("/region-summaries")
    public List<RegionSummaryResponse> getRegionSummaries(
            @RequestParam("unit") RegionUnit unit,
            @RequestParam(defaultValue = "APT") Set<HousingType> housingTypes,
            @RequestParam(defaultValue = "SALE") DealKind dealKind) {
        return regionSummaryService.findRegionSummaries(unit, housingTypes, dealKind);
    }

    /** 누른 건물을 선으로 강조할 때 쓰는 경계. 경계가 없으면 boundary 가 null, 건물이 없으면 404. */
    @GetMapping("/buildings/{id}/boundary")
    public BuildingBoundaryResponse getBuildingBoundary(@PathVariable Long id) {
        return buildingService.findBuildingBoundary(id);
    }
}
