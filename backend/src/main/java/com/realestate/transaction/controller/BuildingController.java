package com.realestate.transaction.controller;

import com.realestate.transaction.dto.BuildingDetailResponse;
import com.realestate.transaction.dto.BuildingSummaryResponse;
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
    public List<BuildingSummaryResponse> getBuildings(@RequestParam @NotBlank String umdNm) {
        return buildingService.findBuildings(umdNm);
    }

    @GetMapping("/{id}")
    public BuildingDetailResponse getBuildingDetail(@PathVariable Long id) {
        return buildingService.findBuildingDetail(id);
    }
}
