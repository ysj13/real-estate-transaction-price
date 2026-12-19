-- 지도에 마커를 찍을 건물 좌표. 설계: docs/erd.md 의 building_map
-- 설계안은 PostGIS geometry(중심점, 단지 경계, 동 모양)지만, 지금은 마커만 필요해서 위도·경도만 둔다.
-- 경계와 동 모양이 필요해지면 PostGIS 로 바꾼다.
CREATE TABLE building_map (
    building_id BIGINT        PRIMARY KEY REFERENCES building(id),
    latitude    NUMERIC(9, 6) NOT NULL,
    longitude   NUMERIC(9, 6) NOT NULL,
    source      VARCHAR(20)   NOT NULL,
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);

COMMENT ON TABLE  building_map             IS '건물 지도 정보 (마커 좌표). 건물 1개에 0~1개';
COMMENT ON COLUMN building_map.building_id IS '건물 ID (PK 이면서 FK)';
COMMENT ON COLUMN building_map.latitude    IS '마커 위도 (WGS84)';
COMMENT ON COLUMN building_map.longitude   IS '마커 경도 (WGS84)';
COMMENT ON COLUMN building_map.source      IS '좌표 출처. VWORLD_PARCEL(지번 지오코딩), VWORLD_ROAD(도로명 지오코딩)';
COMMENT ON COLUMN building_map.updated_at  IS '좌표를 마지막으로 넣은 시각';
