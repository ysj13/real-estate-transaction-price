package com.realestate.transaction.controller;

import com.realestate.transaction.dto.BuildingBoundaryResponse;
import com.realestate.transaction.dto.MapMarkerResponse;
import com.realestate.transaction.dto.RegionBoundaryResponse;
import com.realestate.transaction.service.BuildingService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/map")
@RequiredArgsConstructor
public class MapController {

    private final BuildingService buildingService;

    /** 지도에 찍을 단지 마커 목록. 지금은 강남구 전체. 좌표가 없는 단지는 빠진다. */
    @GetMapping("/markers")
    public List<MapMarkerResponse> getMarkers() {
        return buildingService.findMapMarkers();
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
