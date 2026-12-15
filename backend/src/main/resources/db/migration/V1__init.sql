-- 건물(단지). 아파트는 단지 전체가 한 행이다.
CREATE TABLE building (
    id           BIGSERIAL PRIMARY KEY,
    housing_type VARCHAR(20)  NOT NULL DEFAULT 'APT',
    source_seq   VARCHAR(30)  NOT NULL,      -- 실거래가 API의 단지 일련번호 (aptSeq)
    sgg_cd       CHAR(5)      NOT NULL,      -- 법정동 시군구 코드
    umd_cd       CHAR(5)      NOT NULL,      -- 법정동 읍면동 코드
    umd_nm       VARCHAR(60)  NOT NULL,
    jibun        VARCHAR(20),
    road_address VARCHAR(100),
    name         VARCHAR(100) NOT NULL,
    build_year   SMALLINT,
    UNIQUE (housing_type, source_seq)
);
CREATE INDEX idx_building_region ON building (sgg_cd, umd_cd);

-- 매매 실거래. 거래 고유 번호가 없어 (sgg_cd, deal_ym) 단위로 지우고 다시 넣는다.
CREATE TABLE sale_transaction (
    id              BIGSERIAL PRIMARY KEY,
    building_id     BIGINT       NOT NULL REFERENCES building(id),
    sgg_cd          CHAR(5)      NOT NULL,
    deal_ym         CHAR(6)      NOT NULL,   -- 수집할 때 요청한 계약년월 (YYYYMM)
    deal_date       DATE         NOT NULL,
    deal_amount     INT          NOT NULL,   -- 만원
    exclusive_area  NUMERIC(9,4),            -- ㎡
    floor           SMALLINT,
    dong            VARCHAR(400),
    deal_type       VARCHAR(20),             -- 중개거래 / 직거래
    is_canceled     BOOLEAN      NOT NULL DEFAULT false,
    canceled_date   DATE,
    registered_date DATE,
    collected_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_sale_building_date ON sale_transaction (building_id, deal_date DESC);
CREATE INDEX idx_sale_sync ON sale_transaction (sgg_cd, deal_ym);
