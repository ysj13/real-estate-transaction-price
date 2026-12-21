package com.realestate.transaction.dto;

import com.realestate.transaction.domain.Building;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 단지 상세 정보.
 * regionName 은 시도와 시군구 이름(예: 서울특별시 서초구)이고, 수집 대상에 없는 시군구면 null.
 * 세대수·동수·주차대수·사용승인일·용적률·건폐율은 대장(없으면 K-apt) 값이고, 없으면 null.
 * exclusiveAreas 는 실거래에 나온 전용면적(㎡)을 중복 없이 작은 순으로 모은 값이다. 거래가 없으면 빈 목록.
 */
public record BuildingDetailResponse(
        Long id,
        String name,
        String regionName,
        String legalDongName,
        String jibun,
        String roadAddress,
        Integer buildYear,
        LocalDate approvedDate,
        Integer householdCount,
        Integer dongCount,
        Integer parkingCount,
        BigDecimal floorAreaRatio,
        BigDecimal buildingCoverageRatio,
        boolean isMixedUse,
        boolean isLandLeasehold,
        List<BigDecimal> exclusiveAreas
) {

    public static BuildingDetailResponse of(Building building, String regionName, List<BigDecimal> exclusiveAreas) {
        return new BuildingDetailResponse(
                building.getId(),
                building.getName(),
                regionName,
                building.getLegalDongName(),
                building.getJibun(),
                building.getRoadAddress(),
                building.getBuildYear(),
                building.getApprovedDate(),
                building.getHouseholdCount(),
                building.getDongCount(),
                building.getParkingCount(),
                building.getFloorAreaRatio(),
                building.getBuildingCoverageRatio(),
                building.isMixedUse(),
                building.isLandLeasehold(),
                exclusiveAreas
        );
    }
}
