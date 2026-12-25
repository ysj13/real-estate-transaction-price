package com.realestate.transaction.controller;

import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.RentResponse;
import com.realestate.transaction.dto.TradeResponse;
import com.realestate.transaction.service.BuildingService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/buildings")
@RequiredArgsConstructor
public class BuildingController {

    private final BuildingService buildingService;

    @GetMapping("/{id}")
    public BuildingDetailResponse getBuildingDetail(@PathVariable Long id) {
        return buildingService.findBuildingDetail(id);
    }

    /** 건물의 매매 거래 전부. 계약일 최신순. */
    @GetMapping("/{id}/trades")
    public List<TradeResponse> getTrades(@PathVariable Long id) {
        return buildingService.findTrades(id);
    }

    /** 건물의 전세·월세 거래 전부. 계약일 최신순. */
    @GetMapping("/{id}/rents")
    public List<RentResponse> getRents(@PathVariable Long id) {
        return buildingService.findRents(id);
    }
}
