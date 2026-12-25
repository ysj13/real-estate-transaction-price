-- 전세·월세 거래를 담는 테이블.
-- 매매(sale_transaction)와 칸이 절반쯤 달라 따로 둔다: 보증금·월세·계약 기간·갱신 여부가 있고 해제·거래 유형·동·등기일이 없다.
-- 전세와 월세는 같은 API 가 같이 주고 칸도 같아서 나누지 않는다. 월세가 0 이면 전세다.
-- 건물·헐린 건물·평형에 붙이는 방식은 매매와 같다.

CREATE TABLE rent_transaction (
    id                     BIGSERIAL PRIMARY KEY,
    building_id            BIGINT REFERENCES building (id) ON DELETE SET NULL,
    closed_building_id     BIGINT REFERENCES closed_building (id) ON DELETE SET NULL,
    building_area_type_id  BIGINT REFERENCES building_area_type (id) ON DELETE SET NULL,
    housing_type           VARCHAR(20)  NOT NULL,
    sigungu_code           VARCHAR(5)   NOT NULL,
    legal_dong_name        VARCHAR(60)  NOT NULL,
    jibun                  VARCHAR(20),
    complex_name           VARCHAR(100),
    deal_date              DATE         NOT NULL,
    deposit                INTEGER      NOT NULL,
    monthly_rent           INTEGER      NOT NULL,
    exclusive_area         NUMERIC(9, 4),
    floor                  INTEGER,
    build_year             INTEGER,
    contract_start_month   DATE,
    contract_end_month     DATE,
    contract_type          VARCHAR(20),
    used_renewal_right     BOOLEAN      NOT NULL DEFAULT false,
    previous_deposit       INTEGER,
    previous_monthly_rent  INTEGER,
    CONSTRAINT ck_rent_transaction_one_building CHECK (building_id IS NULL OR closed_building_id IS NULL)
);

CREATE INDEX idx_rent_building_date      ON rent_transaction (building_id, deal_date DESC);
CREATE INDEX idx_rent_building_area_type ON rent_transaction (building_area_type_id);
CREATE INDEX idx_rent_closed_building    ON rent_transaction (closed_building_id) WHERE closed_building_id IS NOT NULL;
CREATE INDEX idx_rent_sync               ON rent_transaction (sigungu_code, housing_type, deal_date);

COMMENT ON TABLE  rent_transaction                       IS '전세·월세 거래 한 건. 모든 주거 형태가 같이 쓴다. 월세가 0 이면 전세다. 원본은 raw.api_response 에 있다';
COMMENT ON COLUMN rent_transaction.building_id           IS '붙은 건물. 찾는 방식은 매매와 같다. 찾지 못하면 비어 있다';
COMMENT ON COLUMN rent_transaction.closed_building_id    IS '붙은 헐린 건물. 계약일에 서 있다가 그 뒤 헐린 건물의 거래에만 있다. building_id 와 둘 중 하나만 있거나 둘 다 비어 있다';
COMMENT ON COLUMN rent_transaction.building_area_type_id IS '이 거래가 속한 평형. 붙은 건물의 평형 가운데 전용면적이 거래와 1㎡ 미만으로 다른 것 중 가장 가까운 것. 없으면 NULL';
COMMENT ON COLUMN rent_transaction.housing_type          IS '주거 형태. 받은 API 가 정한다. APT 아파트, ROW 연립·다세대, OFFI 오피스텔';
COMMENT ON COLUMN rent_transaction.sigungu_code          IS '수집할 때 요청한 시군구 코드. 시군구 + 계약월로 지우고 다시 넣는 기준';
COMMENT ON COLUMN rent_transaction.legal_dong_name       IS '법정동 이름, 받은 그대로 (umdNm)';
COMMENT ON COLUMN rent_transaction.jibun                 IS '지번, 받은 그대로 (jibun)';
COMMENT ON COLUMN rent_transaction.complex_name          IS '단지명, 받은 그대로';
COMMENT ON COLUMN rent_transaction.deal_date             IS '계약일';
COMMENT ON COLUMN rent_transaction.deposit               IS '보증금 (만원)';
COMMENT ON COLUMN rent_transaction.monthly_rent          IS '월세 (만원). 0 이면 전세';
COMMENT ON COLUMN rent_transaction.exclusive_area        IS '전용면적 (㎡)';
COMMENT ON COLUMN rent_transaction.floor                 IS '층';
COMMENT ON COLUMN rent_transaction.build_year            IS '건축연도 (buildYear)';
COMMENT ON COLUMN rent_transaction.contract_start_month  IS '계약 기간의 시작 월 (그 달 1일로 적는다). 받은 값(contractTerm)이 비어 있으면 NULL';
COMMENT ON COLUMN rent_transaction.contract_end_month    IS '계약 기간의 끝 월 (그 달 1일로 적는다)';
COMMENT ON COLUMN rent_transaction.contract_type         IS '계약 구분, 받은 그대로. 신규, 갱신 (contractType)';
COMMENT ON COLUMN rent_transaction.used_renewal_right    IS '계약갱신요구권을 썼는지 (useRRRight)';
COMMENT ON COLUMN rent_transaction.previous_deposit      IS '종전 계약의 보증금 (만원). 갱신 계약에만 있다';
COMMENT ON COLUMN rent_transaction.previous_monthly_rent IS '종전 계약의 월세 (만원). 갱신 계약에만 있다';
