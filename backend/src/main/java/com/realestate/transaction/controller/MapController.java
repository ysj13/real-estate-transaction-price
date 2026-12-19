package com.realestate.transaction.controller;

import com.realestate.transaction.dto.MapMarkerResponse;
import com.realestate.transaction.service.BuildingService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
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
}
