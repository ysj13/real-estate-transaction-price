-- 실거래가 수집 기능을 위한 테이블. 수집 → 원본 저장 → 변환·반영 순서로 쓴다.
--   raw.api_response   받은 응답 항목을 그대로 보존 (원본 층)
--   collection_target  수집할 시군구 목록
--   collection_job     시군구 + 계약월 단위의 수집 진행 기록

-- 1) 원본 층. 서비스 코드와 화면용 API 는 읽지 않고, 변환 서비스만 읽는다.
CREATE SCHEMA raw;

CREATE TABLE raw.api_response (
    id           BIGSERIAL PRIMARY KEY,
    source       VARCHAR(40) NOT NULL,
    request_key  VARCHAR(40) NOT NULL,
    payload      JSONB       NOT NULL,
    collected_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_api_response_request ON raw.api_response (source, request_key);

COMMENT ON SCHEMA raw                             IS '외부 API 응답을 받은 그대로 보존하는 원본 층';
COMMENT ON TABLE  raw.api_response                IS '외부 API 응답 항목 1건이 한 행. 같은 (source, request_key) 를 다시 받으면 지우고 다시 넣는다';
COMMENT ON COLUMN raw.api_response.source         IS '어떤 API 인지. MOLIT_APARTMENT_TRADE(국토교통부 아파트 매매 실거래가 상세 자료)';
COMMENT ON COLUMN raw.api_response.request_key    IS '조회 조건. 실거래가는 시군구 코드-계약년월 (예: 11680-202610)';
COMMENT ON COLUMN raw.api_response.payload        IS '응답 항목 1건. 필드 이름과 값을 외부 응답 그대로 둔다 (값은 문자열)';
COMMENT ON COLUMN raw.api_response.collected_at   IS '수집 시각';

-- 2) 수집 대상 시군구. 실거래가 API 의 LAWD_CD 로 쓰는 법정동 시군구 코드.
CREATE TABLE collection_target (
    sigungu_code VARCHAR(5)  PRIMARY KEY,
    name         VARCHAR(60) NOT NULL,
    is_active    BOOLEAN     NOT NULL DEFAULT true
);

COMMENT ON TABLE  collection_target              IS '수집 대상 시군구. 행정구역이 바뀌면 여기만 고친다';
COMMENT ON COLUMN collection_target.sigungu_code IS '법정동 시군구 코드 5자리. 구가 있는 시는 구 단위 (수원시 장안구 41111)';
COMMENT ON COLUMN collection_target.name         IS '시도와 시군구 이름 (예: 경기도 수원시 장안구)';
COMMENT ON COLUMN collection_target.is_active    IS '수집 여부. 없어진 코드는 지우지 않고 false 로 둔다';

-- 수도권 83개 (서울 25, 인천 11, 경기 47). 2026-12-20 브이월드 시군구 목록 기준이며 실거래가 API 응답을 확인했다.
-- 없어진 코드(인천 28110·28140·28260, 화성시 41590)는 0건을 돌려주므로 넣지 않는다.
INSERT INTO collection_target (sigungu_code, name) VALUES
    ('11110', '서울특별시 종로구'),
    ('11140', '서울특별시 중구'),
    ('11170', '서울특별시 용산구'),
    ('11200', '서울특별시 성동구'),
    ('11215', '서울특별시 광진구'),
    ('11230', '서울특별시 동대문구'),
    ('11260', '서울특별시 중랑구'),
    ('11290', '서울특별시 성북구'),
    ('11305', '서울특별시 강북구'),
    ('11320', '서울특별시 도봉구'),
    ('11350', '서울특별시 노원구'),
    ('11380', '서울특별시 은평구'),
    ('11410', '서울특별시 서대문구'),
    ('11440', '서울특별시 마포구'),
    ('11470', '서울특별시 양천구'),
    ('11500', '서울특별시 강서구'),
    ('11530', '서울특별시 구로구'),
    ('11545', '서울특별시 금천구'),
    ('11560', '서울특별시 영등포구'),
    ('11590', '서울특별시 동작구'),
    ('11620', '서울특별시 관악구'),
    ('11650', '서울특별시 서초구'),
    ('11680', '서울특별시 강남구'),
    ('11710', '서울특별시 송파구'),
    ('11740', '서울특별시 강동구'),
    ('28125', '인천광역시 제물포구'),
    ('28155', '인천광역시 영종구'),
    ('28177', '인천광역시 미추홀구'),
    ('28185', '인천광역시 연수구'),
    ('28200', '인천광역시 남동구'),
    ('28237', '인천광역시 부평구'),
    ('28245', '인천광역시 계양구'),
    ('28275', '인천광역시 서해구'),
    ('28290', '인천광역시 검단구'),
    ('28710', '인천광역시 강화군'),
    ('28720', '인천광역시 옹진군'),
    ('41111', '경기도 수원시 장안구'),
    ('41113', '경기도 수원시 권선구'),
    ('41115', '경기도 수원시 팔달구'),
    ('41117', '경기도 수원시 영통구'),
    ('41131', '경기도 성남시 수정구'),
    ('41133', '경기도 성남시 중원구'),
    ('41135', '경기도 성남시 분당구'),
    ('41150', '경기도 의정부시'),
    ('41171', '경기도 안양시 만안구'),
    ('41173', '경기도 안양시 동안구'),
    ('41192', '경기도 부천시 원미구'),
    ('41194', '경기도 부천시 소사구'),
    ('41196', '경기도 부천시 오정구'),
    ('41210', '경기도 광명시'),
    ('41220', '경기도 평택시'),
    ('41250', '경기도 동두천시'),
    ('41271', '경기도 안산시 상록구'),
    ('41273', '경기도 안산시 단원구'),
    ('41281', '경기도 고양시 덕양구'),
    ('41285', '경기도 고양시 일산동구'),
    ('41287', '경기도 고양시 일산서구'),
    ('41290', '경기도 과천시'),
    ('41310', '경기도 구리시'),
    ('41360', '경기도 남양주시'),
    ('41370', '경기도 오산시'),
    ('41390', '경기도 시흥시'),
    ('41410', '경기도 군포시'),
    ('41430', '경기도 의왕시'),
    ('41450', '경기도 하남시'),
    ('41461', '경기도 용인시 처인구'),
    ('41463', '경기도 용인시 기흥구'),
    ('41465', '경기도 용인시 수지구'),
    ('41480', '경기도 파주시'),
    ('41500', '경기도 이천시'),
    ('41550', '경기도 안성시'),
    ('41570', '경기도 김포시'),
    ('41591', '경기도 화성시 만세구'),
    ('41593', '경기도 화성시 효행구'),
    ('41595', '경기도 화성시 병점구'),
    ('41597', '경기도 화성시 동탄구'),
    ('41610', '경기도 광주시'),
    ('41630', '경기도 양주시'),
    ('41650', '경기도 포천시'),
    ('41670', '경기도 여주시'),
    ('41800', '경기도 연천군'),
    ('41820', '경기도 가평군'),
    ('41830', '경기도 양평군');

-- 3) 수집 진행 기록. 실패한 작업만 다시 돌리고, 하루 호출 한도를 넘으면 다음 날 이어서 한다.
CREATE TABLE collection_job (
    id              BIGSERIAL PRIMARY KEY,
    source          VARCHAR(40) NOT NULL,
    sigungu_code    VARCHAR(5)  NOT NULL REFERENCES collection_target (sigungu_code),
    deal_year_month VARCHAR(6)  NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    item_count      INTEGER,
    error_message   TEXT,
    started_at      TIMESTAMPTZ,
    finished_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (source, sigungu_code, deal_year_month),
    CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED'))
);

CREATE INDEX idx_collection_job_status ON collection_job (status);

COMMENT ON TABLE  collection_job                 IS '수집 작업. (source, 시군구, 계약년월) 하나가 한 행이고, 다시 수집하면 같은 행을 갱신한다';
COMMENT ON COLUMN collection_job.source          IS '어떤 API 인지. raw.api_response.source 와 같은 값';
COMMENT ON COLUMN collection_job.sigungu_code    IS '수집한 시군구 코드';
COMMENT ON COLUMN collection_job.deal_year_month IS '수집한 계약년월 (YYYYMM)';
COMMENT ON COLUMN collection_job.status          IS '상태. PENDING(대기), RUNNING(실행 중), SUCCEEDED(성공), FAILED(실패)';
COMMENT ON COLUMN collection_job.item_count      IS '받은 항목 수. 성공하기 전에는 NULL';
COMMENT ON COLUMN collection_job.error_message   IS '실패 원인. 성공하면 NULL';
COMMENT ON COLUMN collection_job.started_at      IS '마지막 실행을 시작한 시각';
COMMENT ON COLUMN collection_job.finished_at     IS '마지막 실행이 끝난 시각';
COMMENT ON COLUMN collection_job.created_at      IS '작업을 처음 만든 시각';
