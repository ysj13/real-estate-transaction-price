package com.realestate.transaction.service;

import com.realestate.transaction.domain.Building;
import com.realestate.transaction.dto.NearbyResponse;
import com.realestate.transaction.exception.BuildingNotFoundException;
import com.realestate.transaction.repository.BuildingRepository;
import com.realestate.transaction.repository.SubwayStationRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 건물 주변 정보 조회. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, timeoutString = "${query.timeout-seconds}")
public class NearbyService {

    /** 주변으로 보는 직선거리(미터) */
    private static final int NEARBY_METERS = 1000;

    private final BuildingRepository buildingRepository;
    private final SubwayStationRepository subwayStationRepository;

    /** 건물에서 직선거리 1km 안의 지하철역. 건물이 없으면 BuildingNotFoundException, 건물에 좌표가 없으면 빈 목록. */
    public NearbyResponse findNearby(Long buildingId) {
        Building building = buildingRepository.findById(buildingId)
                .orElseThrow(() -> new BuildingNotFoundException(buildingId));
        if (building.getLatitude() == null || building.getLongitude() == null) {
            return NearbyResponse.of(List.of());
        }
        return NearbyResponse.of(subwayStationRepository.findWithin(building.getLatitude(), building.getLongitude(), NEARBY_METERS));
    }
}
