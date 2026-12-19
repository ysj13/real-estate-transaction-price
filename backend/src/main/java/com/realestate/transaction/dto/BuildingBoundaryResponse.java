package com.realestate.transaction.dto;

import com.fasterxml.jackson.annotation.JsonRawValue;

/**
 * 단지 경계.
 *
 * @param buildingId 건물 ID
 * @param boundary   GeoJSON MultiPolygon (WGS84, 경도·위도 순서). DB 의 JSON 을 그대로 내보낸다. 경계가 없으면 null
 */
public record BuildingBoundaryResponse(
        Long buildingId,
        @JsonRawValue String boundary
) {
}
