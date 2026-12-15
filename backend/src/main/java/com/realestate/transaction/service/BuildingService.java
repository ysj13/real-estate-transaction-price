package com.realestate.transaction.service;

import com.realestate.transaction.domain.Building;
import com.realestate.transaction.dto.BuildingSummaryResponse;
import com.realestate.transaction.repository.BuildingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BuildingService {

    private final BuildingRepository buildingRepository;

    // test
    private static final String GANGNAM_SGG_CD = "11680";

    /** 읍면동 이름으로 단지 목록을 조회한다. */
    public List<BuildingSummaryResponse> findBuildings(String umdNm) {
        List<Building> buildings = buildingRepository.findBySggCdAndUmdNmOrderByName(GANGNAM_SGG_CD, umdNm);

        return buildings.stream()
                .map(BuildingSummaryResponse::from)
                .toList();
    }
}
