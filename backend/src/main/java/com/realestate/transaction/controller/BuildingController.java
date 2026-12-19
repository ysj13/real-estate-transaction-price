package com.realestate.transaction.controller;

import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.BuildingSummaryResponse;
import com.realestate.transaction.dto.MonthlyPriceResponse;
import com.realestate.transaction.dto.TradeResponse;
import com.realestate.transaction.service.BuildingService;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/buildings")
@RequiredArgsConstructor
public class BuildingController {

    private final BuildingService buildingService;

    @GetMapping
    public List<BuildingSummaryResponse> getBuildings(@RequestParam @NotBlank String legalDongName) {
        return buildingService.findBuildings(legalDongName);
    }

    @GetMapping("/{id}")
    public BuildingDetailResponse getBuildingDetail(@PathVariable Long id) {
        return buildingService.findBuildingDetail(id);
    }

    @GetMapping("/{id}/trades")
    public List<TradeResponse> getRecentTrades(@PathVariable Long id,
                                               @RequestParam(defaultValue = "20") int limit) {
        return buildingService.findRecentTrades(id, limit);
    }

    @GetMapping("/{id}/monthly-prices")
    public List<MonthlyPriceResponse> getMonthlyPrices(@PathVariable Long id) {
        return buildingService.findMonthlyPrices(id);
    }
}
