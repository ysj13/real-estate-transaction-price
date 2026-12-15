-- 실거래가 상세 자료 API가 주는 필드를 빠짐없이 저장하도록 컬럼을 추가한다.

-- 건물: 지번·도로명 주소의 원본 구성 요소와 토지임대부 여부
ALTER TABLE building
    ADD COLUMN land_cd           VARCHAR(1),            -- landCd 법정동 지번 코드
    ADD COLUMN bonbun            VARCHAR(4),            -- bonbun 법정동 본번
    ADD COLUMN bubun             VARCHAR(4),            -- bubun 법정동 부번
    ADD COLUMN road_nm           VARCHAR(100),          -- roadNm 도로명
    ADD COLUMN road_nm_sgg_cd    VARCHAR(5),            -- roadNmSggCd 도로명 시군구 코드
    ADD COLUMN road_nm_cd        VARCHAR(7),            -- roadNmCd 도로명 코드
    ADD COLUMN road_nm_seq       VARCHAR(2),            -- roadNmSeq 도로명 일련번호 코드
    ADD COLUMN road_nmb_cd       VARCHAR(1),            -- roadNmbCd 도로명 지상지하 코드
    ADD COLUMN road_nm_bonbun    VARCHAR(5),            -- roadNmBonbun 도로명 건물 본번
    ADD COLUMN road_nm_bubun     VARCHAR(5),            -- roadNmBubun 도로명 건물 부번
    ADD COLUMN is_land_leasehold BOOLEAN NOT NULL DEFAULT false;  -- landLeaseholdGbn 토지임대부 아파트 여부

-- 거래: 거래 주체와 중개사 소재지
ALTER TABLE sale_transaction
    ADD COLUMN seller_type  VARCHAR(100),               -- slerGbn 매도자 (개인/법인/공공기관/기타)
    ADD COLUMN buyer_type   VARCHAR(100),               -- buyerGbn 매수자 (개인/법인/공공기관/기타)
    ADD COLUMN agent_sgg_nm TEXT;                       -- estateAgentSggNm 중개사 소재지 (명세상 최대 3000자)

-- 엔티티를 String, Integer 로 단순하게 매핑할 수 있도록 고정 길이 문자와 SMALLINT 를 바꾼다.
-- (ddl-auto=validate 는 CHAR 와 VARCHAR, SMALLINT 와 INTEGER 를 서로 다른 타입으로 본다.)
ALTER TABLE building
    ALTER COLUMN sgg_cd     TYPE VARCHAR(5),
    ALTER COLUMN umd_cd     TYPE VARCHAR(5),
    ALTER COLUMN build_year TYPE INTEGER;

ALTER TABLE sale_transaction
    ALTER COLUMN sgg_cd  TYPE VARCHAR(5),
    ALTER COLUMN deal_ym TYPE VARCHAR(6),
    ALTER COLUMN floor   TYPE INTEGER;
