-- 건물의 세대수·동수·주차대수·사용승인일·용적률·건폐율을 정하는 곳을 하나(BuildingInfoResolver)로 모은다.
-- 받아 오는 기능은 출처별 테이블에만 넣는다: 건축물대장 → building_register, 평형 → building_area_type, K-apt → kapt_complex.
-- building 의 값은 그 세 테이블에서 정해진 순서로 골라 다시 계산한 결과다.

CREATE TABLE building_register (
    building_id             BIGINT PRIMARY KEY REFERENCES building (id),
    household_count         INTEGER,
    is_split_by_dong        BOOLEAN NOT NULL DEFAULT FALSE,
    dong_count              INTEGER,
    parking_count           INTEGER,
    approved_date           DATE,
    floor_area_ratio        NUMERIC(7, 2),
    building_coverage_ratio NUMERIC(7, 2)
);

COMMENT ON TABLE  building_register                         IS '건축물대장(총괄표제부·표제부)에서 읽은 단지 값. 대장에 없는 항목은 NULL';
COMMENT ON COLUMN building_register.household_count         IS '세대수';
COMMENT ON COLUMN building_register.is_split_by_dong        IS '한 필지를 여러 단지가 같이 써서, 동별 세대수를 거래된 동으로 나눠 구한 세대수인지';
COMMENT ON COLUMN building_register.dong_count              IS '세대가 있는 동 수';
COMMENT ON COLUMN building_register.parking_count           IS '주차대수';
COMMENT ON COLUMN building_register.approved_date           IS '사용승인일';
COMMENT ON COLUMN building_register.floor_area_ratio        IS '용적률 %';
COMMENT ON COLUMN building_register.building_coverage_ratio IS '건폐율 %';

-- K-apt 값은 자료실 파일 한 벌만 둔다. 단지마다 부르던 기본정보·상세정보 API 값은 지운다.
ALTER TABLE kapt_complex
    DROP COLUMN household_count,
    DROP COLUMN ho_count,
    DROP COLUMN dong_count,
    DROP COLUMN approved_date,
    DROP COLUMN parking_count,
    DROP COLUMN basis,
    DROP COLUMN detail,
    DROP COLUMN basis_checked,
    DROP COLUMN detail_checked;

ALTER TABLE kapt_complex RENAME COLUMN file_household_count TO household_count;
ALTER TABLE kapt_complex RENAME COLUMN file_dong_count TO dong_count;
ALTER TABLE kapt_complex RENAME COLUMN file_approved_date TO approved_date;
ALTER TABLE kapt_complex RENAME COLUMN file_parking_count TO parking_count;

COMMENT ON TABLE  kapt_complex                 IS 'K-apt 단지. 단지코드·이름·법정동은 목록 API, 나머지는 자료실의 단지 기본정보 파일에서 받은 값';
COMMENT ON COLUMN kapt_complex.address         IS '지번 주소 (법정동주소). 끝에 단지명이 붙어 있다';
COMMENT ON COLUMN kapt_complex.road_address    IS '도로명 주소 (도로명주소). 시도부터 적혀 있다';
COMMENT ON COLUMN kapt_complex.household_count IS '세대수 (파일의 세대수)';
COMMENT ON COLUMN kapt_complex.dong_count      IS '동수 (파일의 동수)';
COMMENT ON COLUMN kapt_complex.approved_date   IS '사용승인일 (파일의 사용승인일)';
COMMENT ON COLUMN kapt_complex.parking_count   IS '주차대수 (파일의 총주차대수)';
COMMENT ON COLUMN kapt_complex.file_date       IS '값을 받은 파일을 뽑은 날. 파일에 없던 단지는 NULL';

-- 건물과 K-apt 단지의 연결은 kapt_complex.building_id 한 곳에만 둔다. register_pk 는 채우는 곳이 없다.
ALTER TABLE building
    DROP COLUMN kapt_code,
    DROP COLUMN register_pk;

COMMENT ON COLUMN building.household_count_source IS '세대수 출처. REGISTER 건축물대장, AREA_TYPE 평형별 세대수 합, REGISTER_DONG 대장 동별 세대수를 나눈 값, KAPT K-apt';
COMMENT ON COLUMN building.dong_count_source      IS '동수 출처. REGISTER 건축물대장, KAPT K-apt';
COMMENT ON COLUMN building.parking_count_source   IS '주차대수 출처. REGISTER 건축물대장, KAPT K-apt';
COMMENT ON COLUMN building.approved_date_source   IS '사용승인일 출처. REGISTER 건축물대장, KAPT K-apt';
