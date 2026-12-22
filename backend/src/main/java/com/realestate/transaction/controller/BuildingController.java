package com.realestate.transaction.controller;

import com.realestate.transaction.dto.BuildingDetailResponse;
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

    @GetMapping("/{id}/trades")
    public List<TradeResponse> getRecentTrades(@PathVariable Long id,
                                               @RequestParam(defaultValue = "20") int limit) {
        return buildingService.findRecentTrades(id, limit);
    }
}
