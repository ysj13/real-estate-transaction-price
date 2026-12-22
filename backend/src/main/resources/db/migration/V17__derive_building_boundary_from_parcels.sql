-- 단지 경계(building_map.boundary)를 고치는 길을 하나로 모은다.
-- 전에는 대표 지번 필지 하나를 받는 기능과, 부속지번 필지를 받아 합치는 기능이 둘 다 building_map.boundary 를 고치고
-- boundary_source 로 누가 넣었는지 구분했다. 이제 필지는 모두 building_parcel 에 두고, 단지 경계는 거기서 계산한 값이다.

-- 대표 지번 필지를 모든 단지에 넣는다. 대표 지번 하나로 받아 둔 단지 경계는 그 필지의 경계다.
INSERT INTO building_parcel (building_id, pnu, boundary, checked)
SELECT a.building_id, a.pnu,
       CASE WHEN m.boundary_source = 'VWORLD_PARCEL' THEN m.boundary END,
       m.boundary_source IS NOT DISTINCT FROM 'VWORLD_PARCEL'
FROM building_address a
LEFT JOIN building_map m ON m.building_id = a.building_id
WHERE a.is_main AND a.pnu IS NOT NULL
ON CONFLICT (building_id, pnu) DO NOTHING;

ALTER TABLE building_map DROP COLUMN boundary_source;

CREATE INDEX idx_building_parcel_pnu ON building_parcel (pnu);

COMMENT ON TABLE  building_parcel          IS '단지의 필지. 대표 지번과 건축물대장 부속지번. 경계는 연속지적도에서 받은 값';
COMMENT ON COLUMN building_parcel.checked  IS '연속지적도에서 찾아봤는지. 찾아봤는데 boundary 가 NULL 이면 없는 필지';
COMMENT ON COLUMN building_map.boundary    IS '단지 경계. building_parcel 의 필지 경계를 합쳐 계산한 값 (ParcelBoundaryRunner)';
