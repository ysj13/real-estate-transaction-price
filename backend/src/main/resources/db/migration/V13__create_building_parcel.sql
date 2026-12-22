-- 단지가 깔고 앉은 필지. 대표 지번 한 필지만으로는 단지 모양이 다 나오지 않는 단지가 있어서
-- 건축물대장 부속지번의 필지를 더해 building_map.boundary 를 다시 만든다.
CREATE TABLE building_parcel (
    id          BIGSERIAL PRIMARY KEY,
    building_id BIGINT      NOT NULL REFERENCES building (id),
    pnu         VARCHAR(19) NOT NULL,
    boundary    JSONB,
    checked     BOOLEAN     NOT NULL DEFAULT FALSE,
    UNIQUE (building_id, pnu)
);

COMMENT ON TABLE  building_parcel             IS '단지의 필지 (대표 지번 + 건축물대장 부속지번). 부속지번이 있는 단지만 들어 있다';
COMMENT ON COLUMN building_parcel.building_id IS '건물 ID';
COMMENT ON COLUMN building_parcel.pnu         IS '필지 고유 번호 19자리';
COMMENT ON COLUMN building_parcel.boundary    IS '필지 경계. GeoJSON MultiPolygon (WGS84, 경도·위도 순서). 아직 받지 않았거나 연속지적도에 없으면 NULL';
COMMENT ON COLUMN building_parcel.checked     IS '연속지적도에서 찾아봤는지. TRUE 인데 boundary 가 NULL 이면 없는 필지';

COMMENT ON COLUMN building_map.boundary_source IS '경계 출처. VWORLD_PARCEL(연속지적도의 대표 지번 필지), VWORLD_PARCELS(대표 지번과 부속지번 필지를 합친 것)';
