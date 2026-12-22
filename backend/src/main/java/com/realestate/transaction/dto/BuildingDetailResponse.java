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
 * areaTypes 는 건축물대장의 평형별 세대수와 공급면적이다. 대장에서 못 찾은 단지는 빈 목록.
 * 대장의 전용면적은 실거래의 전용면적과 소수점 아래가 조금 다를 수 있다.
 * latitude·longitude 는 지도 마커 좌표(WGS84)이고, 좌표를 못 찾은 단지는 null.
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
        List<BigDecimal> exclusiveAreas,
        List<AreaType> areaTypes,
        BigDecimal latitude,
        BigDecimal longitude
) {

    /**
     * @param exclusiveArea  전용면적 ㎡
     * @param supplyArea     공급면적 ㎡ (전용 + 주거공용). 알 수 없으면 null
     * @param householdCount 세대 수
     */
    public record AreaType(BigDecimal exclusiveArea, BigDecimal supplyArea, int householdCount) {
    }

    public static BuildingDetailResponse of(Building building, String regionName, List<BigDecimal> exclusiveAreas,
                                            List<AreaType> areaTypes, BigDecimal latitude, BigDecimal longitude) {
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
                exclusiveAreas,
                areaTypes,
                latitude,
                longitude
        );
    }
}
