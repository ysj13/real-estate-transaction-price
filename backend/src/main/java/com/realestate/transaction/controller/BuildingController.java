package com.realestate.transaction.controller;

import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.NearbyResponse;
import com.realestate.transaction.dto.RentResponse;
import com.realestate.transaction.dto.SaleResponse;
import com.realestate.transaction.service.BuildingService;
import com.realestate.transaction.service.NearbyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/buildings")
@RequiredArgsConstructor
public class BuildingController {

    private final BuildingService buildingService;
    private final NearbyService nearbyService;

    @GetMapping("/{id}")
    public BuildingDetailResponse getBuildingDetail(@PathVariable Long id) {
        return buildingService.findBuildingDetail(id);
    }

    /** 건물의 매매 거래 전부. 계약일 최신순. */
    @GetMapping("/{id}/sales")
    public List<SaleResponse> getSales(@PathVariable Long id) {
        return buildingService.findSales(id);
    }

    /** 건물의 전세·월세 거래 전부. 계약일 최신순. */
    @GetMapping("/{id}/rents")
    public List<RentResponse> getRents(@PathVariable Long id) {
        return buildingService.findRents(id);
    }

    /** 건물 주변 정보. 지금은 직선거리 1km 안의 지하철역만 있다. */
    @GetMapping("/{id}/nearby")
    public NearbyResponse getNearby(@PathVariable Long id) {
        return nearbyService.findNearby(id);
    }
}
