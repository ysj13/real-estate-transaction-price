package com.realestate.transaction.dto;

import com.realestate.transaction.repository.BuildingRepository.DongCountRow;

/** 법정동 하나와 그 동의 단지 수. */
public record DongResponse(
        String umdNm,
        long buildingCount
) {

    public static DongResponse from(DongCountRow row) {
        return new DongResponse(row.getUmdNm(), row.getBuildingCount());
    }
}
