package com.realestate.transaction.dto;

import com.realestate.transaction.domain.Building;

/** 단지 목록의 한 줄. */
public record BuildingSummaryResponse(
        Long id,
        String name,
        Integer buildYear
) {
    public static BuildingSummaryResponse from(Building building) {
        return new BuildingSummaryResponse(
                building.getId(),
                building.getName(),
                building.getBuildYear()
        );
    }
}
