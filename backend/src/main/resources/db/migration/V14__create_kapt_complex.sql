-- K-apt(공동주택관리정보시스템) 단지. 받은 값을 building 에 섞지 않고 그대로 둔다.
-- building 의 세대수·동수·주차대수·사용승인일은 건축물대장 → 평형별 세대수 합 → K-apt 순서로 채우고,
-- 어디서 온 값인지 building 의 *_source 에 적는다.
CREATE TABLE kapt_complex (
    kapt_code        VARCHAR(20)  PRIMARY KEY,
    name             VARCHAR(100) NOT NULL,
    legal_dong_code  VARCHAR(10)  NOT NULL,
    address          VARCHAR(200),
    jibun            VARCHAR(20),
    road_address     VARCHAR(200),
    household_count  INTEGER,
    ho_count         INTEGER,
    dong_count       INTEGER,
    approved_date    DATE,
    parking_count    INTEGER,
    basis            JSONB,
    detail           JSONB,
    basis_checked    BOOLEAN NOT NULL DEFAULT FALSE,
    detail_checked   BOOLEAN NOT NULL DEFAULT FALSE,
    building_id      BIGINT REFERENCES building (id)
);

CREATE INDEX idx_kapt_complex_legal_dong ON kapt_complex (legal_dong_code);
CREATE UNIQUE INDEX idx_kapt_complex_building ON kapt_complex (building_id) WHERE building_id IS NOT NULL;

COMMENT ON TABLE  kapt_complex                 IS 'K-apt 단지. 목록·기본정보·상세정보 API 에서 받은 값';
COMMENT ON COLUMN kapt_complex.kapt_code       IS 'K-apt 단지코드 (kaptCode)';
COMMENT ON COLUMN kapt_complex.name            IS '단지명 (kaptName)';
COMMENT ON COLUMN kapt_complex.legal_dong_code IS '법정동 코드 10자리 (bjdCode)';
COMMENT ON COLUMN kapt_complex.address         IS '지번 주소 (kaptAddr). 끝에 단지명이 붙어 있다';
COMMENT ON COLUMN kapt_complex.jibun           IS 'address 에서 뽑은 지번. 예: 660-4';
COMMENT ON COLUMN kapt_complex.road_address    IS '도로명 주소 (doroJuso). 시도부터 적혀 있다';
COMMENT ON COLUMN kapt_complex.household_count IS '세대수 (kaptdaCnt)';
COMMENT ON COLUMN kapt_complex.ho_count        IS '호수 (hoCnt)';
COMMENT ON COLUMN kapt_complex.dong_count      IS '동수 (kaptDongCnt)';
COMMENT ON COLUMN kapt_complex.approved_date   IS '사용승인일 (kaptUsedate)';
COMMENT ON COLUMN kapt_complex.parking_count   IS '주차대수. 지상(kaptdPcnt) + 지하(kaptdPcntu)';
COMMENT ON COLUMN kapt_complex.basis           IS '기본정보 응답 원본';
COMMENT ON COLUMN kapt_complex.detail          IS '상세정보 응답 원본';
COMMENT ON COLUMN kapt_complex.basis_checked   IS '기본정보를 불러 봤는지';
COMMENT ON COLUMN kapt_complex.detail_checked  IS '상세정보를 불러 봤는지';
COMMENT ON COLUMN kapt_complex.building_id     IS '연결한 건물. 같은 법정동에서 지번이나 도로명 주소가 같은 건물이 하나일 때만 연결한다';

ALTER TABLE building
    ADD COLUMN household_count_source VARCHAR(20),
    ADD COLUMN dong_count_source      VARCHAR(20),
    ADD COLUMN parking_count_source   VARCHAR(20),
    ADD COLUMN approved_date_source   VARCHAR(20);

COMMENT ON COLUMN building.household_count_source IS '세대수 출처. REGISTER 건축물대장, AREA_TYPE 평형별 세대수 합, KAPT K-apt. 모르면 NULL';
COMMENT ON COLUMN building.dong_count_source      IS '동수 출처. REGISTER 건축물대장, KAPT K-apt. 모르면 NULL';
COMMENT ON COLUMN building.parking_count_source   IS '주차대수 출처. REGISTER 건축물대장, KAPT K-apt. 모르면 NULL';
COMMENT ON COLUMN building.approved_date_source   IS '사용승인일 출처. REGISTER 건축물대장, KAPT K-apt. 모르면 NULL';
