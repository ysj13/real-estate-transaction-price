package com.realestate.transaction.dto;

import com.realestate.transaction.domain.Building;

import java.math.BigDecimal;
import java.util.List;

/**
 * 단지 상세 정보.
 * areas 는 실거래에 나온 전용면적(㎡)을 중복 없이 작은 순으로 모은 값이다. 거래가 없으면 빈 목록.
 */
public record BuildingDetailResponse(
        Long id,
        String name,
        String umdNm,
        String jibun,
        String roadAddress,
        Integer buildYear,
        List<BigDecimal> areas
) {

    public static BuildingDetailResponse of(Building building, List<BigDecimal> areas) {
        return new BuildingDetailResponse(
                building.getId(),
                building.getName(),
                building.getUmdNm(),
                building.getJibun(),
                building.getRoadAddress(),
                building.getBuildYear(),
                areas
        );
    }
}
