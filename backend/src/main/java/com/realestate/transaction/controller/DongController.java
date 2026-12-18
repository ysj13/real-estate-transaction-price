package com.realestate.transaction.controller;

import com.realestate.transaction.dto.DongResponse;
import com.realestate.transaction.service.BuildingService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/dongs")
@RequiredArgsConstructor
public class DongController {

    private final BuildingService buildingService;

    /** 단지가 있는 법정동 목록. 지금은 강남구만. */
    @GetMapping
    public List<DongResponse> getDongs() {
        return buildingService.findDongs();
    }
}
