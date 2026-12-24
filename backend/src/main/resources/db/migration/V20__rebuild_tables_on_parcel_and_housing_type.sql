-- 건물을 만드는 기준을 실거래에서 건축물대장으로 바꾼다.
-- 지금까지는 실거래의 단지 일련번호 하나가 건물 한 줄이었다. 대장이나 K-apt 가 단지를 나누는 단위와 어긋나서
-- 세대수를 동으로 나누는 것 같은 보정이 계속 붙었다. 이제 건물 한 줄은 대장의 필지 + 주거 형태다.
--  - 건물: 대장에 그 주거 형태의 호(단독은 건물)가 있는 필지마다 한 줄. 같은 공동주택코드를 가진 필지는 한 건물로 묶는다.
--  - 거래: 지번으로 만든 필지 번호와 주거 형태가 같은 건물에 붙는다. 그런 건물이 없으면 building_id 를 비워 둔다.
--  - 주거 형태 값은 지금까지 쓰던 코드 그대로다. APT 아파트, ROW 연립·다세대, OFFI 오피스텔, DET 단독·다가구.
-- 옛 테이블 9개는 지우지 않고 legacy 스키마로 옮긴다. 새 건물과 견주어 본 뒤 따로 지운다.
-- 옮기기 전 자료는 data/backup/old-design-tables-20261224.dump 에도 있다 (pg_dump -Fc).
-- 대장 원본(register_*), 실거래 원본(raw.api_response), 수집 관리(collection_*)는 그대로 쓴다.

CREATE SCHEMA legacy;

ALTER TABLE sale_transaction   SET SCHEMA legacy;
ALTER TABLE trade_source       SET SCHEMA legacy;
ALTER TABLE building_address   SET SCHEMA legacy;
ALTER TABLE building_map       SET SCHEMA legacy;
ALTER TABLE building_area_type SET SCHEMA legacy;
ALTER TABLE building_parcel    SET SCHEMA legacy;
ALTER TABLE building_register  SET SCHEMA legacy;
ALTER TABLE kapt_complex       SET SCHEMA legacy;
ALTER TABLE building           SET SCHEMA legacy;

COMMENT ON SCHEMA legacy IS '2026-12-24 에 바꾸기 전의 테이블. 실거래 단지 일련번호로 건물을 만들던 구조. 새 구조를 확인한 뒤 지운다';

CREATE TABLE building (
    id                       BIGSERIAL PRIMARY KEY,
    housing_type             VARCHAR(20)   NOT NULL,
    pnu                      VARCHAR(19)   NOT NULL,
    name                     VARCHAR(200),
    sigungu_code             VARCHAR(5)    NOT NULL,
    legal_dong_code          VARCHAR(5)    NOT NULL,
    legal_dong_name          VARCHAR(60)   NOT NULL,
    jibun                    VARCHAR(20),
    road_address             VARCHAR(300),
    latitude                 NUMERIC(9, 6),
    longitude                NUMERIC(9, 6),
    boundary                 JSONB,
    approved_date            DATE,
    household_count          INTEGER,
    dong_count               INTEGER,
    max_floor                INTEGER,
    parking_count            INTEGER,
    floor_area_ratio         NUMERIC(7, 2),
    building_coverage_ratio  NUMERIC(7, 2),
    CONSTRAINT uq_building UNIQUE (housing_type, pnu)
);

CREATE INDEX idx_building_lat_lng ON building (latitude, longitude);
CREATE INDEX idx_building_region  ON building (sigungu_code, legal_dong_code);

COMMENT ON TABLE  building                          IS '건물 한 줄 = 건축물대장의 필지 + 주거 형태. 같은 공동주택코드를 가진 필지는 한 건물이다. 평형과 거래가 여기에 붙는다';
COMMENT ON COLUMN building.id                       IS '건물 번호';
COMMENT ON COLUMN building.housing_type             IS '주거 형태. APT 아파트, ROW 연립·다세대, OFFI 오피스텔, DET 단독·다가구';
COMMENT ON COLUMN building.pnu                      IS '대표 필지 번호 19자리. 필지가 여럿이면 호가 가장 많은 필지. 다시 적재할 때 같은 건물인지 알아보는 기준';
COMMENT ON COLUMN building.name                     IS '건물명 (대장 bldNm). 대표 필지의 총괄표제부 건물명, 없으면 그 주거 형태 동의 표제부에서 가장 흔한 이름. 단독은 대부분 비어 있다';
COMMENT ON COLUMN building.sigungu_code             IS '시군구 코드 5자리';
COMMENT ON COLUMN building.legal_dong_code          IS '법정동 코드 뒤 5자리';
COMMENT ON COLUMN building.legal_dong_name          IS '법정동 이름. 대장의 대지위치에서 시도·시군구와 지번을 뺀 부분';
COMMENT ON COLUMN building.jibun                    IS '대표 필지의 지번. 산이면 앞에 산이 붙는다';
COMMENT ON COLUMN building.road_address             IS '도로명 주소 (대장 newPlatPlc). 시도부터 적힌 값';
COMMENT ON COLUMN building.latitude                 IS '마커 위도. 속한 필지의 도형을 합친 것(경계)의 중심 (연속지적도)';
COMMENT ON COLUMN building.longitude                IS '마커 경도. 속한 필지의 도형을 합친 것(경계)의 중심 (연속지적도)';
COMMENT ON COLUMN building.boundary                 IS '경계. 속한 필지의 도형을 합친 GeoJSON MultiPolygon (연속지적도)';
COMMENT ON COLUMN building.approved_date            IS '사용승인일. 그 주거 형태의 호가 있는 동 가운데 가장 이른 날 (대장 useAprDay)';
COMMENT ON COLUMN building.household_count          IS '세대수. 대장 전유부에서 그 주거 형태인 호의 수. 단독·다가구는 가구수 (대장 fmlyCnt)';
COMMENT ON COLUMN building.dong_count               IS '동수. 그 주거 형태의 호가 있는 동의 수';
COMMENT ON COLUMN building.max_floor                IS '최고 층수. 그 주거 형태의 호가 있는 동의 지상 층수 가운데 가장 큰 값 (대장 grndFlrCnt)';
COMMENT ON COLUMN building.parking_count            IS '주차대수. 필지마다 총괄표제부 값, 없거나 0 이면 표제부의 합을 구해 건물의 필지를 더한다. 0 이거나 세대당 5대를 넘으면 NULL';
COMMENT ON COLUMN building.floor_area_ratio         IS '용적률 (%). 대표 필지의 값';
COMMENT ON COLUMN building.building_coverage_ratio  IS '건폐율 (%). 대표 필지의 값';

CREATE TABLE building_parcel (
    pnu           VARCHAR(19)  NOT NULL,
    housing_type  VARCHAR(20)  NOT NULL,
    building_id   BIGINT       NOT NULL REFERENCES building (id) ON DELETE CASCADE,
    PRIMARY KEY (pnu, housing_type)
);

CREATE INDEX idx_building_parcel_building ON building_parcel (building_id);

COMMENT ON TABLE  building_parcel               IS '건물에 속한 필지. 거래의 필지 번호로 건물을 찾는 표. 필지가 하나인 건물도 모두 들어 있다';
COMMENT ON COLUMN building_parcel.pnu           IS '필지 번호 19자리';
COMMENT ON COLUMN building_parcel.housing_type  IS '주거 형태. 필지 + 주거 형태가 기본 키라서 한 필지의 같은 주거 형태는 건물 하나에만 속한다';
COMMENT ON COLUMN building_parcel.building_id   IS '건물';

CREATE TABLE building_area_type (
    id               BIGSERIAL PRIMARY KEY,
    building_id      BIGINT         NOT NULL REFERENCES building (id) ON DELETE CASCADE,
    exclusive_area   NUMERIC(9, 2)  NOT NULL,
    supply_area      NUMERIC(9, 2),
    household_count  INTEGER        NOT NULL,
    CONSTRAINT uq_building_area_type UNIQUE (building_id, exclusive_area)
);

COMMENT ON TABLE  building_area_type                  IS '건물의 평형. 전용면적마다 한 줄 (대장 전유부)';
COMMENT ON COLUMN building_area_type.building_id      IS '건물';
COMMENT ON COLUMN building_area_type.exclusive_area   IS '전용면적 (㎡)';
COMMENT ON COLUMN building_area_type.supply_area      IS '공급면적 (㎡). 전용 + 주거공용. 주거공용을 찾지 못하면 비어 있다';
COMMENT ON COLUMN building_area_type.household_count  IS '그 전용면적인 호의 수';

CREATE TABLE sale_transaction (
    id                BIGSERIAL PRIMARY KEY,
    building_id       BIGINT REFERENCES building (id) ON DELETE SET NULL,
    housing_type      VARCHAR(20)   NOT NULL,
    sigungu_code      VARCHAR(5)    NOT NULL,
    legal_dong_name   VARCHAR(60)   NOT NULL,
    jibun             VARCHAR(20),
    complex_name      VARCHAR(100),
    deal_date         DATE          NOT NULL,
    deal_amount       INTEGER       NOT NULL,
    exclusive_area    NUMERIC(9, 4),
    total_floor_area  NUMERIC(11, 4),
    land_area         NUMERIC(11, 4),
    dong              VARCHAR(400),
    floor             INTEGER,
    build_year        INTEGER,
    deal_type         VARCHAR(20),
    is_canceled       BOOLEAN       NOT NULL DEFAULT false,
    canceled_date     DATE,
    registered_date   DATE
);

CREATE INDEX idx_sale_building_date ON sale_transaction (building_id, deal_date DESC);
CREATE INDEX idx_sale_building_area ON sale_transaction (building_id, exclusive_area);
CREATE INDEX idx_sale_sync          ON sale_transaction (sigungu_code, housing_type, deal_date);

COMMENT ON TABLE  sale_transaction                   IS '매매 거래 한 건. 모든 주거 형태가 같이 쓴다. 원본은 raw.api_response 에 있다';
COMMENT ON COLUMN sale_transaction.building_id       IS '건물. 필지 번호 + 주거 형태로 찾지 못하면 비어 있다';
COMMENT ON COLUMN sale_transaction.housing_type      IS '주거 형태. APT 아파트, ROW 연립·다세대, OFFI 오피스텔, DET 단독·다가구';
COMMENT ON COLUMN sale_transaction.sigungu_code      IS '수집할 때 요청한 시군구 코드. 시군구 + 계약월로 지우고 다시 넣는 기준';
COMMENT ON COLUMN sale_transaction.legal_dong_name   IS '법정동 이름, 받은 그대로 (umdNm)';
COMMENT ON COLUMN sale_transaction.jibun             IS '지번, 받은 그대로 (jibun). 단독·다가구는 일부가 가려져 있다';
COMMENT ON COLUMN sale_transaction.complex_name      IS '단지명, 받은 그대로 (aptNm). 한 건물로 묶인 단지를 거래 목록에서 구분한다';
COMMENT ON COLUMN sale_transaction.deal_date         IS '계약일';
COMMENT ON COLUMN sale_transaction.deal_amount       IS '거래금액 (만원)';
COMMENT ON COLUMN sale_transaction.exclusive_area    IS '전용면적 (㎡). 단독·다가구는 없다';
COMMENT ON COLUMN sale_transaction.total_floor_area  IS '연면적 (㎡). 단독·다가구만 있다';
COMMENT ON COLUMN sale_transaction.land_area         IS '대지면적 (㎡). 단독·다가구만 있다';
COMMENT ON COLUMN sale_transaction.dong              IS '동 (aptDong)';
COMMENT ON COLUMN sale_transaction.floor             IS '층. 단독·다가구는 없다';
COMMENT ON COLUMN sale_transaction.build_year        IS '건축연도 (buildYear)';
COMMENT ON COLUMN sale_transaction.deal_type         IS '거래 유형. 중개거래, 직거래 (dealingGbn)';
COMMENT ON COLUMN sale_transaction.is_canceled       IS '해제 여부';
COMMENT ON COLUMN sale_transaction.canceled_date     IS '해제일';
COMMENT ON COLUMN sale_transaction.registered_date   IS '등기일';
