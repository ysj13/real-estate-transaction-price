-- 지도에서 누른 단지·지역을 선으로 강조하기 위한 경계.
-- 지금은 받아서 그대로 그리기만 하므로 GeoJSON(jsonb)으로 둔다. 공간 검색이 필요해지면 PostGIS 로 바꾼다.

-- 단지 경계: 대표 지번의 필지 모양. 경계를 못 구한 건물은 NULL
ALTER TABLE building_map
    ADD COLUMN boundary        JSONB,
    ADD COLUMN boundary_source VARCHAR(20);

COMMENT ON TABLE  building_map                 IS '건물 지도 정보 (마커 좌표, 단지 경계). 건물 1개에 0~1개';
COMMENT ON COLUMN building_map.boundary        IS '단지 경계. GeoJSON MultiPolygon (WGS84, 경도·위도 순서). 없으면 NULL';
COMMENT ON COLUMN building_map.boundary_source IS '경계 출처. VWORLD_PARCEL(연속지적도의 대표 지번 필지)';

-- 지역 경계: 시도, 시군구, 법정동
CREATE TABLE region_boundary (
    code       VARCHAR(10) PRIMARY KEY,
    level      VARCHAR(10) NOT NULL,
    name       VARCHAR(60) NOT NULL,
    boundary   JSONB       NOT NULL,
    source     VARCHAR(20) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_region_boundary_level ON region_boundary (level);

COMMENT ON TABLE  region_boundary            IS '지역 경계 (시도, 시군구, 법정동)';
COMMENT ON COLUMN region_boundary.code       IS '지역 코드. 시도 2자리(11), 시군구 5자리(11680), 법정동 8자리(11680106)';
COMMENT ON COLUMN region_boundary.level      IS '단계. SIDO, SIGUNGU, DONG';
COMMENT ON COLUMN region_boundary.name       IS '지역 이름 (서울특별시, 강남구, 대치동)';
COMMENT ON COLUMN region_boundary.boundary   IS '경계. GeoJSON MultiPolygon (WGS84, 경도·위도 순서)';
COMMENT ON COLUMN region_boundary.source     IS '경계 출처. VWORLD(브이월드 행정구역 경계)';
COMMENT ON COLUMN region_boundary.updated_at IS '경계를 마지막으로 넣은 시각';
