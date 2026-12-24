package com.realestate.transaction.dto;

import com.fasterxml.jackson.annotation.JsonRawValue;

/**
 * 건물 경계.
 *
 * @param boundary 건물에 속한 필지의 도형을 합친 GeoJSON MultiPolygon (WGS84, 경도·위도 순서). DB 의 JSON 을 그대로 내보낸다. 경계가 없으면 null
 */
public record BuildingBoundaryResponse(
        @JsonRawValue String boundary
) {
}
