package com.realestate.transaction.dto;

import com.realestate.transaction.domain.Building;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 건물 상세 정보.
 * housingType 은 주거 형태다 (APT 아파트, OFFI 오피스텔, ROW 연립·다세대).
 * name 은 대장의 건물명이고 없으면 실거래 단지명, 둘 다 없으면 null.
 * regionName 은 시도와 시군구 이름(예: 서울특별시 서초구)이고, 법정동(legal_dong)에 없는 시군구면 null.
 * roadAddress 는 시도부터 적힌 도로명 주소다 (예: 서울특별시 송파구 송파대로 345 (가락동)).
 * 사용승인일·세대수·동수·최고 층수·주차대수·용적률·건폐율은 건축물대장 값이고, 없으면 null.
 * exclusiveAreas 는 실거래에 나온 전용면적(㎡)을 중복 없이 작은 순으로 모은 값이다. 거래가 없으면 빈 목록.
 * areaTypes 는 건축물대장의 평형별 세대수와 공급면적이다. 평형이 없는 건물은 빈 목록.
 * areaTypesMatchTrades 는 대장의 평형이 실거래 전용면적과 맞는지다. false 면 평형별 세대수를 보여 주지 않는다. 견줄 거래가 없는 건물은 true.
 * 대장의 전용면적은 실거래의 전용면적과 소수점 아래가 조금 다를 수 있다.
 * pageTitle 은 이 건물을 열었을 때 브라우저 탭에 적는 제목이다 (BuildingPageText).
 * latitude·longitude 는 지도 마커 좌표(WGS84)이고, 좌표를 못 찾은 건물은 null.
 */
public record BuildingDetailResponse(
        Long id,
        String housingType,
        String name,
        String regionName,
        String legalDongName,
        String jibun,
        String roadAddress,
        LocalDate approvedDate,
        Integer householdCount,
        Integer dongCount,
        Integer maxFloor,
        Integer parkingCount,
        BigDecimal floorAreaRatio,
        BigDecimal buildingCoverageRatio,
        List<BigDecimal> exclusiveAreas,
        List<AreaType> areaTypes,
        boolean areaTypesMatchTrades,
        BigDecimal latitude,
        BigDecimal longitude,
        String pageTitle
) {

    /**
     * @param exclusiveArea  전용면적 ㎡
     * @param supplyArea     공급면적 ㎡ (전용 + 주거공용). 알 수 없으면 null
     * @param householdCount 세대 수
     */
    public record AreaType(BigDecimal exclusiveArea, BigDecimal supplyArea, int householdCount) {
    }

    public static BuildingDetailResponse of(Building building, String regionName, List<BigDecimal> exclusiveAreas,
                                            List<AreaType> areaTypes, boolean areaTypesMatchTrades) {
        return new BuildingDetailResponse(
                building.getId(),
                building.getHousingType(),
                building.getDisplayName(),
                regionName,
                building.getLegalDongName(),
                building.getJibun(),
                building.getRoadAddress(),
                building.getApprovedDate(),
                building.getHouseholdCount(),
                building.getDongCount(),
                building.getMaxFloor(),
                building.getParkingCount(),
                building.getFloorAreaRatio(),
                building.getBuildingCoverageRatio(),
                exclusiveAreas,
                areaTypes,
                areaTypesMatchTrades,
                building.getLatitude(),
                building.getLongitude(),
                BuildingPageText.titleOf(building, regionName)
        );
    }
}
