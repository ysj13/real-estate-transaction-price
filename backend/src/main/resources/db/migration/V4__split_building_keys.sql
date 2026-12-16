-- 건물을 찾는 열쇠(실거래가 단지 코드, 주소)를 별도 테이블로 나누고,
-- 건축물대장·K-apt 정보를 담을 컬럼을 추가한다. 설계: docs/erd.md
--
-- 기존 데이터는 이렇게 옮긴다.
--   building.source_seq                      → trade_source.source_seq
--   building.land_cd, bonbun, bubun          → building_address.pnu
--   building.road_nm_sgg_cd, road_nm_cd,
--            road_nmb_cd, road_nm_bonbun,
--            road_nm_bubun                   → building_address.road_key
--   building.road_nm                         → building_address.road_name
-- road_nm_seq(도로명 일련번호 코드)는 옮기지 않는다. 주소를 찾는 데 쓰지 않고, 실거래가를 다시 받으면 복원된다.

-- 1. 실거래가 단지 코드: 건물 1개에 여러 개 (예: 압구정 현대6차, 7차)
CREATE TABLE trade_source (
    id           BIGSERIAL    PRIMARY KEY,
    building_id  BIGINT       NOT NULL REFERENCES building(id),
    housing_type VARCHAR(20)  NOT NULL,
    source_seq   VARCHAR(30)  NOT NULL,
    source_name  VARCHAR(100) NOT NULL,
    UNIQUE (housing_type, source_seq)
);
CREATE INDEX idx_trade_source_building ON trade_source (building_id);

INSERT INTO trade_source (building_id, housing_type, source_seq, source_name)
SELECT id, housing_type, source_seq, name
FROM building;

-- 2. 주소: 건물 1개에 여러 개 (도로명주소 여러 개, 필지 여러 개, 옛 지번과 새 지번)
--    road_key 와 pnu 는 고유하지 않다.
--    한 도로명주소를 단지 둘이 함께 쓰거나(개포우성 1·2차), 한 필지에 단지가 둘인 경우(개포동 12)가 있다.
CREATE TABLE building_address (
    id          BIGSERIAL    PRIMARY KEY,
    building_id BIGINT       NOT NULL REFERENCES building(id),
    road_key    VARCHAR(30),
    road_name   VARCHAR(100),
    pnu         VARCHAR(19),
    is_main     BOOLEAN      NOT NULL DEFAULT false
);
CREATE INDEX idx_building_address_building ON building_address (building_id);
CREATE INDEX idx_building_address_road_key ON building_address (road_key);
CREATE INDEX idx_building_address_pnu      ON building_address (pnu);

-- road_key: 도로명코드 12자리(시군구 5 + 도로명 7) - 지하 여부 - 건물 본번 - 건물 부번. 예: 116804166843-0-15-0
-- pnu: 시군구 5 + 법정동 5 + 필지 구분 1 + 본번 4 + 부번 4.
--      실거래가 landCd 1(대지)은 PNU 1(일반)이다. 다른 값은 확인하지 못해 비워 둔다.
-- 두 열쇠가 모두 없는 건물은 주소 행을 만들지 않는다.
INSERT INTO building_address (building_id, road_key, road_name, pnu, is_main)
SELECT id, road_key, road_name, pnu, true
FROM (
    SELECT id,
           CASE WHEN road_nm_sgg_cd <> '' AND road_nm_cd <> '' AND road_nm_bonbun ~ '^[0-9]+$'
                THEN road_nm_sgg_cd || road_nm_cd
                     || '-' || COALESCE(NULLIF(road_nmb_cd, ''), '0')
                     || '-' || road_nm_bonbun::int
                     || '-' || COALESCE(NULLIF(road_nm_bubun, '')::int, 0)
           END AS road_key,
           NULLIF(road_nm, '') AS road_name,
           CASE WHEN land_cd = '1' AND bonbun ~ '^[0-9]+$'
                THEN sgg_cd || umd_cd || '1' || lpad(bonbun, 4, '0') || lpad(COALESCE(NULLIF(bubun, ''), '0'), 4, '0')
           END AS pnu
    FROM building
) b
WHERE road_key IS NOT NULL OR pnu IS NOT NULL;

-- 3. 거래: 어느 실거래가 단지(차수)의 거래인지, 어떤 유형의 거래인지
ALTER TABLE sale_transaction
    ADD COLUMN trade_source_id BIGINT REFERENCES trade_source(id),
    ADD COLUMN housing_type    VARCHAR(20);

UPDATE sale_transaction t
SET trade_source_id = ts.id,
    housing_type    = ts.housing_type
FROM trade_source ts
WHERE ts.building_id = t.building_id;

ALTER TABLE sale_transaction
    ALTER COLUMN trade_source_id SET NOT NULL,
    ALTER COLUMN housing_type    SET NOT NULL;
CREATE INDEX idx_sale_trade_source ON sale_transaction (trade_source_id);

-- 4. 건물: 옮긴 컬럼을 지우고, 대장·K-apt 정보 컬럼을 추가한다.
--    source_seq 를 지우면 UNIQUE (housing_type, source_seq) 제약도 함께 지워진다.
ALTER TABLE building
    DROP COLUMN source_seq,
    DROP COLUMN land_cd,
    DROP COLUMN bonbun,
    DROP COLUMN bubun,
    DROP COLUMN road_nm,
    DROP COLUMN road_nm_sgg_cd,
    DROP COLUMN road_nm_cd,
    DROP COLUMN road_nm_seq,
    DROP COLUMN road_nmb_cd,
    DROP COLUMN road_nm_bonbun,
    DROP COLUMN road_nm_bubun,
    ADD COLUMN approved_date    DATE,
    ADD COLUMN household_count  INTEGER,
    ADD COLUMN dong_count       INTEGER,
    ADD COLUMN parking_count    INTEGER,
    ADD COLUMN floor_area_ratio NUMERIC(7, 2),
    ADD COLUMN is_mixed_use     BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN register_pk      VARCHAR(30) UNIQUE,
    ADD COLUMN kapt_code        VARCHAR(20) UNIQUE;

-- 5. 설명
COMMENT ON TABLE building IS '건물. 화면에 보여 주는 단위로, 아파트는 단지 하나, 오피스텔·빌라·단독은 대개 건물 한 채';
COMMENT ON COLUMN building.housing_type     IS '대표 주택 유형. APT 아파트, OFFI 오피스텔, ROW 연립·다세대, DET 단독·다가구';
COMMENT ON COLUMN building.name             IS '건물명. 건축물대장, 없으면 실거래가 단지명';
COMMENT ON COLUMN building.jibun            IS '대표 지번 (화면 표시용). 찾는 데는 building_address.pnu 를 쓴다';
COMMENT ON COLUMN building.road_address     IS '대표 도로명 주소 (화면 표시용). 찾는 데는 building_address.road_key 를 쓴다';
COMMENT ON COLUMN building.build_year       IS '준공 연도. 건축물대장이 없어도 실거래가 buildYear 로 채운다';
COMMENT ON COLUMN building.approved_date    IS '사용승인일 (건축물대장 useAprDay)';
COMMENT ON COLUMN building.household_count  IS '세대수 (건축물대장 hhldCnt, 없으면 K-apt)';
COMMENT ON COLUMN building.dong_count       IS '동수 (건축물대장 mainBldCnt, 없으면 K-apt)';
COMMENT ON COLUMN building.parking_count    IS '주차대수 (건축물대장 totPkngCnt, 없으면 K-apt)';
COMMENT ON COLUMN building.floor_area_ratio IS '용적률, % (건축물대장 vlRat)';
COMMENT ON COLUMN building.is_mixed_use     IS '주상복합 여부';
COMMENT ON COLUMN building.register_pk      IS '건축물대장 관리번호 (mgmBldrgstPk). 대장에 없는 건물은 NULL';
COMMENT ON COLUMN building.kapt_code        IS 'K-apt 단지코드 (kaptCode). 없으면 NULL';

COMMENT ON TABLE trade_source IS '실거래가 단지 코드. 건물 하나에 여러 개가 붙을 수 있다 (예: 압구정 현대6차, 7차)';
COMMENT ON COLUMN trade_source.id           IS '실거래가 단지 ID';
COMMENT ON COLUMN trade_source.building_id  IS '건물 ID (building.id)';
COMMENT ON COLUMN trade_source.housing_type IS '실거래가 API 종류. APT, OFFI, ROW, DET';
COMMENT ON COLUMN trade_source.source_seq   IS '실거래가 단지 일련번호 (aptSeq)';
COMMENT ON COLUMN trade_source.source_name  IS '실거래가 단지명 (aptNm)';

COMMENT ON TABLE building_address IS '건물을 찾는 주소. 건물 하나에 도로명주소·필지가 여러 개 붙을 수 있다';
COMMENT ON COLUMN building_address.id          IS '주소 ID';
COMMENT ON COLUMN building_address.building_id IS '건물 ID (building.id)';
COMMENT ON COLUMN building_address.road_key    IS '도로명 키. 도로명코드 12자리-지하 여부-건물 본번-건물 부번. 예: 116804166843-0-15-0';
COMMENT ON COLUMN building_address.road_name   IS '도로명 (roadNm)';
COMMENT ON COLUMN building_address.pnu         IS '필지 번호 19자리. 시군구 5 + 법정동 5 + 필지 구분 1 + 본번 4 + 부번 4';
COMMENT ON COLUMN building_address.is_main     IS '대표 주소 여부';

COMMENT ON COLUMN sale_transaction.trade_source_id IS '실거래가 단지 ID (trade_source.id)';
COMMENT ON COLUMN sale_transaction.housing_type    IS '거래 유형. APT, OFFI, ROW, DET';
