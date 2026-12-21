-- 단지의 평형(전용면적)별 세대수와 공급면적. 건축물대장 전유공용면적에서 호별 면적을 모아 만든다.
CREATE TABLE building_area_type (
    id              BIGSERIAL PRIMARY KEY,
    building_id     BIGINT       NOT NULL REFERENCES building (id),
    exclusive_area  NUMERIC(9, 2) NOT NULL,
    supply_area     NUMERIC(9, 2),
    household_count INTEGER      NOT NULL,
    CONSTRAINT uq_building_area_type UNIQUE (building_id, exclusive_area)
);

COMMENT ON TABLE building_area_type IS '단지의 평형별 세대수 (건축물대장 전유공용면적 기준)';
COMMENT ON COLUMN building_area_type.exclusive_area IS '전용면적 ㎡ (소수 둘째 자리로 반올림)';
COMMENT ON COLUMN building_area_type.supply_area IS '공급면적 ㎡ = 전용 + 주거공용(계단·복도·벽체 등). 대장에서 가려낼 수 없으면 NULL';
COMMENT ON COLUMN building_area_type.household_count IS '이 전용면적인 세대 수';
