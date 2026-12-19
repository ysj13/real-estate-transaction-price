package com.realestate.transaction.dto;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.realestate.transaction.repository.BuildingMapRepository.RegionBoundaryRow;

/**
 * 지역 경계 하나.
 *
 * @param code     지역 코드. 시군구 5자리, 법정동 8자리
 * @param level    단계. SIGUNGU, DONG
 * @param name     지역 이름 (강남구, 대치동)
 * @param boundary GeoJSON MultiPolygon (WGS84, 경도·위도 순서). DB 의 JSON 을 그대로 내보낸다
 */
public record RegionBoundaryResponse(
        String code,
        String level,
        String name,
        @JsonRawValue String boundary
) {

    public static RegionBoundaryResponse from(RegionBoundaryRow row) {
        return new RegionBoundaryResponse(row.getCode(), row.getLevel(), row.getName(), row.getBoundary());
    }
}
