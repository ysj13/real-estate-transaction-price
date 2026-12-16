package com.realestate.transaction.dto;

import com.realestate.transaction.domain.Building;

/** 단지 상세 정보. */
public record BuildingDetailResponse(
        Long id,
        String name,
        String umdNm,
        String jibun,
        String roadAddress,
        Integer buildYear
) {

    public static BuildingDetailResponse from(Building building) {
        return new BuildingDetailResponse(
                building.getId(),
                building.getName(),
                building.getUmdNm(),
                building.getJibun(),
                building.getRoadAddress(),
                building.getBuildYear()
        );
    }
}
