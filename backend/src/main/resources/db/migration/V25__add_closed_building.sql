-- 헐린 건물을 따로 둔다. 헐리기 전의 거래가 붙을 곳이다.
-- building 은 지금 서 있는 건물만 담고 키도 그대로다. 헐린 건물은 화면에 보이지 않으므로
-- 거래를 붙이는 데 필요한 값(필지, 주거 형태, 말소일, 평형의 전용면적)만 갖는다.

ALTER TABLE register_unit_area ADD COLUMN closed_date DATE;
COMMENT ON COLUMN register_unit_area.closed_date IS '말소일. 폐쇄말소대장에서 온 말소된 호의 묶음에만 있다. 지금 대장에 있는 호는 비어 있다';

-- 같은 필지·동·용도·전용면적이라도 지금 있는 호와 말소된 호는 다른 묶음이다
ALTER TABLE register_unit_area
    DROP CONSTRAINT register_unit_area_pnu_dong_name_main_purpose_code_exclusiv_key,
    ADD CONSTRAINT uq_register_unit_area
        UNIQUE NULLS NOT DISTINCT (pnu, dong_name, main_purpose_code, exclusive_area, closed_date);

CREATE TABLE closed_building (
    id              BIGSERIAL PRIMARY KEY,
    housing_type    VARCHAR(20) NOT NULL,
    pnu             VARCHAR(19) NOT NULL,
    closed_date     DATE        NOT NULL,
    household_count INTEGER     NOT NULL,
    CONSTRAINT uq_closed_building UNIQUE (pnu, housing_type)
);

COMMENT ON TABLE  closed_building                 IS '헐린 건물 한 줄 = 폐쇄말소대장에 말소된 호가 있는 필지 + 주거 형태. 헐리기 전의 거래가 여기에 붙는다. 화면에는 나오지 않는다';
COMMENT ON COLUMN closed_building.housing_type    IS '주거 형태. APT, ROW, OFFI';
COMMENT ON COLUMN closed_building.pnu             IS '필지 번호 19자리. 거래의 필지 번호로 헐린 건물을 찾는다';
COMMENT ON COLUMN closed_building.closed_date     IS '말소일. 그 필지·주거 형태의 말소된 호 가운데 가장 늦은 날. 이날까지 서 있던 것으로 본다';
COMMENT ON COLUMN closed_building.household_count IS '말소된 호의 수';

CREATE TABLE closed_building_area_type (
    closed_building_id BIGINT         NOT NULL REFERENCES closed_building (id) ON DELETE CASCADE,
    exclusive_area     NUMERIC(9, 2)  NOT NULL,
    PRIMARY KEY (closed_building_id, exclusive_area)
);

COMMENT ON TABLE  closed_building_area_type                    IS '헐린 건물의 평형. 전용면적마다 한 줄. 전용면적으로 건물을 고를 때만 쓴다';
COMMENT ON COLUMN closed_building_area_type.closed_building_id IS '헐린 건물';
COMMENT ON COLUMN closed_building_area_type.exclusive_area     IS '전용면적 ㎡ (소수 둘째 자리)';

ALTER TABLE sale_transaction
    ADD COLUMN closed_building_id BIGINT REFERENCES closed_building (id) ON DELETE SET NULL,
    ADD CONSTRAINT ck_sale_transaction_one_building CHECK (building_id IS NULL OR closed_building_id IS NULL);
CREATE INDEX idx_sale_transaction_closed_building ON sale_transaction (closed_building_id) WHERE closed_building_id IS NOT NULL;

COMMENT ON COLUMN sale_transaction.closed_building_id IS '붙은 헐린 건물. 계약일에 서 있다가 그 뒤 헐린 건물의 거래에만 있다. building_id 와 둘 중 하나만 있거나 둘 다 비어 있다';
