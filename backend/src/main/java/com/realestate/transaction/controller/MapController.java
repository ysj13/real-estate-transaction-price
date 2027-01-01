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

    /**
     * 마커 조회 범위의 위도 차·경도 차 상한(도). 건물을 그리기 시작하는 배율(MapPage.tsx 의 BUILDING_ZOOM)에서
     * 가로 5120px·세로 2880px 화면이 묻는 범위까지 받는다 (화면은 범위를 0.02도 눈금에 맞춰 넓혀 묻는다).
     * 이유: 범위가 넓을수록 조회가 오래 DB 를 잡는다. 화면의 배율이나 눈금을 바꾸면 이 값도 다시 정한다.
     */
    private static final BigDecimal MAX_LATITUDE_SPAN = new BigDecimal("0.1");
    private static final BigDecimal MAX_LONGITUDE_SPAN = new BigDecimal("0.18");

    private final BuildingService buildingService;
    private final RegionSummaryService regionSummaryService;
    private final MarkerQueryLimit markerQueryLimit;

    /**
     * 지도에 찍을 건물 마커 목록. 화면의 남서(sw)·북동(ne) 꼭짓점으로 범위를 받고, housingTypes 의 건물만 돌려준다.
     * housingTypes 는 쉼표로 이어 여러 개를 받는다 (예: APT,OFFI). 좌표가 없는 건물은 빠진다.
     * 건물마다 붙는 가격은 dealKind 의 거래로 낸다 (SALE 매매, JEONSE 전세, MONTHLY_RENT 월세).
     * dealtOnly 가 true 면 그 거래 유형의 거래가 한 건도 없는 건물은 뺀다. 화면이 넓게 볼 때 쓴다.
     * 이유: 거래 없는 건물이 범위 안 건물의 절반을 넘어, 다 보내면 응답이 크고 지도가 가격 없는 마커로 덮인다.
     * 값이 빠졌거나 숫자가 아니거나, 위도·경도의 범위를 벗어났거나, 꼭짓점 위치가 뒤바뀌었거나, 범위가 상한(MAX_LATITUDE_SPAN, MAX_LONGITUDE_SPAN)보다 넓거나, 없는 주거 형태면 400. 조회가 몰리거나 오래 걸리면 503.
     */
    @GetMapping("/markers")
    public List<MapMarkerResponse> getMarkers(
            @RequestParam("swLat") double south,
            @RequestParam("swLng") double west,
            @RequestParam("neLat") double north,
            @RequestParam("neLng") double east,
            @RequestParam(defaultValue = "APT") Set<HousingType> housingTypes,
            @RequestParam(defaultValue = "SALE") DealKind dealKind,
            @RequestParam(defaultValue = "false") boolean dealtOnly) {
        // BigDecimal 로 바로 받으면 1e50000000 같은 값의 뺄셈 하나가 몇십 초씩 걸린다. 그래서 double 로 받아 범위를 먼저 본다
        if (!isLatitude(south) || !isLatitude(north) || !isLongitude(west) || !isLongitude(east)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "좌표가 올바르지 않습니다");
        }
        BigDecimal southLatitude = BigDecimal.valueOf(south);
        BigDecimal westLongitude = BigDecimal.valueOf(west);
        BigDecimal northLatitude = BigDecimal.valueOf(north);
        BigDecimal eastLongitude = BigDecimal.valueOf(east);
        if (southLatitude.compareTo(northLatitude) > 0 || westLongitude.compareTo(eastLongitude) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "남서 꼭짓점이 북동 꼭짓점보다 위나 오른쪽에 있습니다");
        }
        if (northLatitude.subtract(southLatitude).compareTo(MAX_LATITUDE_SPAN) > 0
                || eastLongitude.subtract(westLongitude).compareTo(MAX_LONGITUDE_SPAN) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "조회 범위가 너무 넓습니다");
        }
        return markerQueryLimit.run(() -> buildingService.findMapMarkers(
                southLatitude, westLongitude, northLatitude, eastLongitude, housingTypes, dealKind, dealtOnly));
    }

    /** 숫자가 아닌 값(NaN)이면 비교가 늘 거짓이라 여기서 걸러진다. */
    private static boolean isLatitude(double value) {
        return Math.abs(value) <= 90;
    }

    private static boolean isLongitude(double value) {
        return Math.abs(value) <= 180;
    }

    /**
     * 넓은 배율에서 건물 대신 찍는 지역 요약. unit 은 SIDO, SIGUNGU, DONG 중 하나이고,
     * housingTypes 의 건물이 있는 그 단위의 지역을 전부 돌려준다. 가격은 dealKind 의 거래로 낸다 (SALE 매매, JEONSE 전세).
     * 월세(MONTHLY_RENT)는 가격이 보증금과 월세 둘이라 지역의 값 하나로 낼 수 없어 400.
     */
    @GetMapping("/region-summaries")
    public List<RegionSummaryResponse> getRegionSummaries(
            @RequestParam("unit") RegionUnit unit,
            @RequestParam(defaultValue = "APT") Set<HousingType> housingTypes,
            @RequestParam(defaultValue = "SALE") DealKind dealKind) {
        if (dealKind == DealKind.MONTHLY_RENT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "지역 요약은 월세 가격을 내지 않습니다");
        }
        return regionSummaryService.findRegionSummaries(unit, housingTypes, dealKind);
    }

    /** 누른 건물을 선으로 강조할 때 쓰는 경계. 경계가 없으면 boundary 가 null, 건물이 없으면 404. */
    @GetMapping("/buildings/{id}/boundary")
    public BuildingBoundaryResponse getBuildingBoundary(@PathVariable Long id) {
        return buildingService.findBuildingBoundary(id);
    }
}
