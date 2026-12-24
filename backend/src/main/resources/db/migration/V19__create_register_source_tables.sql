-- 건축물대장 파일을 받은 그대로 담는 테이블 네 개.
-- 지금까지는 실거래로 만든 건물에 맞는 대장 값만 골라 building_register 에 넣었다.
-- 순서를 뒤집어 대장으로 건물을 만들려면 대장 줄이 DB 에 그대로 있어야 한다.
--  - 넣는 범위: 수집 대상 시군구(collection_target)의 주거 필지.
--    주거 필지는 주택 호(아파트·연립·다세대)나 오피스텔 호가 있는 필지와, 주용도가 단독주택·공동주택인 건물이 있는 필지다.
--    그 필지에 있는 줄은 상가동·관리동처럼 주택이 아닌 것도 같이 넣는다.
--  - 전유공용면적은 호마다 넣지 않고 필지·동·용도·전용면적으로 묶어 넣는다 (호별로는 수천만 줄이다).
--  - 넣는 곳은 RegisterSourceLoader 하나다. 시군구 단위로 지우고 다시 넣는다.
-- 지금 있는 building_register, building_area_type, building_parcel 은 그대로 둔다 (화면이 읽는다).

CREATE TABLE register_recap_title (
    id                       BIGSERIAL PRIMARY KEY,
    register_key             VARCHAR(40)  NOT NULL UNIQUE,
    sigungu_code             VARCHAR(5)   NOT NULL,
    legal_dong_code          VARCHAR(5)   NOT NULL,
    land_type                VARCHAR(1),
    bun                      VARCHAR(4),
    ji                       VARCHAR(4),
    pnu                      VARCHAR(19),
    lot_address              VARCHAR(300),
    road_address             VARCHAR(300),
    building_name            VARCHAR(200),
    special_lot_name         VARCHAR(200),
    block_name               VARCHAR(50),
    lot_name                 VARCHAR(50),
    other_lot_count          INTEGER,
    land_area                NUMERIC(14, 4),
    building_area            NUMERIC(14, 4),
    building_coverage_ratio  NUMERIC(12, 4),
    total_floor_area         NUMERIC(14, 4),
    floor_area_for_ratio     NUMERIC(14, 4),
    floor_area_ratio         NUMERIC(12, 4),
    main_purpose_code        VARCHAR(5),
    main_purpose_name        VARCHAR(100),
    other_purpose            VARCHAR(500),
    household_count          INTEGER,
    family_count             INTEGER,
    unit_count               INTEGER,
    main_building_count      INTEGER,
    attached_building_count  INTEGER,
    attached_building_area   NUMERIC(14, 4),
    parking_count            INTEGER,
    permit_date              DATE,
    construction_start_date  DATE,
    approved_date            DATE,
    created_date             DATE
);

CREATE INDEX idx_register_recap_title_pnu      ON register_recap_title (pnu);
CREATE INDEX idx_register_recap_title_sigungu  ON register_recap_title (sigungu_code);

COMMENT ON TABLE  register_recap_title                         IS '건축물대장 총괄표제부. 한 대지에 건물이 둘 이상일 때 그 대지의 건물 전체를 적은 줄 (파일 recap-title.zip)';
COMMENT ON COLUMN register_recap_title.register_key            IS '대장 관리번호 (mgmBldrgstPk)';
COMMENT ON COLUMN register_recap_title.sigungu_code            IS '시군구 코드 5자리 (sigunguCd)';
COMMENT ON COLUMN register_recap_title.legal_dong_code         IS '법정동 코드 뒤 5자리 (bjdongCd)';
COMMENT ON COLUMN register_recap_title.land_type               IS '대지 구분 (platGbCd). 0 대지, 1 산, 2 블록';
COMMENT ON COLUMN register_recap_title.bun                     IS '번 4자리';
COMMENT ON COLUMN register_recap_title.ji                      IS '지 4자리';
COMMENT ON COLUMN register_recap_title.pnu                     IS '필지 고유 번호 19자리. 시군구 + 법정동 + (대지 구분 + 1) + 번 + 지. 대지 구분이 대지·산이 아니거나 번이 0000 이면 필지를 가리키지 못하므로 NULL';
COMMENT ON COLUMN register_recap_title.lot_address             IS '지번 주소 (platPlc)';
COMMENT ON COLUMN register_recap_title.road_address            IS '도로명 주소 (newPlatPlc)';
COMMENT ON COLUMN register_recap_title.building_name           IS '건물명 (bldNm)';
COMMENT ON COLUMN register_recap_title.special_lot_name        IS '특수지명 (splotNm)';
COMMENT ON COLUMN register_recap_title.block_name              IS '블록 (block)';
COMMENT ON COLUMN register_recap_title.lot_name                IS '로트 (lot)';
COMMENT ON COLUMN register_recap_title.other_lot_count         IS '외필지 수 (bylotCnt)';
COMMENT ON COLUMN register_recap_title.land_area               IS '대지면적 ㎡ (platArea)';
COMMENT ON COLUMN register_recap_title.building_area           IS '건축면적 ㎡ (archArea)';
COMMENT ON COLUMN register_recap_title.building_coverage_ratio IS '건폐율 % (bcRat)';
COMMENT ON COLUMN register_recap_title.total_floor_area        IS '연면적 ㎡ (totArea)';
COMMENT ON COLUMN register_recap_title.floor_area_for_ratio    IS '용적률 산정 연면적 ㎡ (vlRatEstmTotArea)';
COMMENT ON COLUMN register_recap_title.floor_area_ratio        IS '용적률 % (vlRat)';
COMMENT ON COLUMN register_recap_title.main_purpose_code       IS '주용도 코드 (mainPurpsCd). 01000 단독주택, 02000 공동주택까지만 나뉜다';
COMMENT ON COLUMN register_recap_title.main_purpose_name       IS '주용도 이름 (mainPurpsCdNm)';
COMMENT ON COLUMN register_recap_title.other_purpose           IS '기타용도 (etcPurps). 사람이 적은 글자';
COMMENT ON COLUMN register_recap_title.household_count         IS '세대수 (hhldCnt)';
COMMENT ON COLUMN register_recap_title.family_count            IS '가구수 (fmlyCnt)';
COMMENT ON COLUMN register_recap_title.unit_count              IS '호수 (hoCnt)';
COMMENT ON COLUMN register_recap_title.main_building_count     IS '주건축물 수 (mainBldCnt)';
COMMENT ON COLUMN register_recap_title.attached_building_count IS '부속건축물 수 (atchBldCnt)';
COMMENT ON COLUMN register_recap_title.attached_building_area  IS '부속건축물 면적 ㎡ (atchBldArea)';
COMMENT ON COLUMN register_recap_title.parking_count           IS '총 주차대수 (totPkngCnt)';
COMMENT ON COLUMN register_recap_title.permit_date             IS '허가일 (pmsDay)';
COMMENT ON COLUMN register_recap_title.construction_start_date IS '착공일 (stcnsDay)';
COMMENT ON COLUMN register_recap_title.approved_date           IS '사용승인일 (useAprDay)';
COMMENT ON COLUMN register_recap_title.created_date            IS '대장 줄이 만들어진 날 (crtnDay)';

CREATE TABLE register_title (
    id                       BIGSERIAL PRIMARY KEY,
    register_key             VARCHAR(40)  NOT NULL UNIQUE,
    is_collective            BOOLEAN      NOT NULL,
    sigungu_code             VARCHAR(5)   NOT NULL,
    legal_dong_code          VARCHAR(5)   NOT NULL,
    land_type                VARCHAR(1),
    bun                      VARCHAR(4),
    ji                       VARCHAR(4),
    pnu                      VARCHAR(19),
    lot_address              VARCHAR(300),
    road_address             VARCHAR(300),
    building_name            VARCHAR(200),
    special_lot_name         VARCHAR(200),
    block_name               VARCHAR(50),
    lot_name                 VARCHAR(50),
    other_lot_count          INTEGER,
    dong_name                VARCHAR(200),
    is_main_building         BOOLEAN,
    land_area                NUMERIC(14, 4),
    building_area            NUMERIC(14, 4),
    building_coverage_ratio  NUMERIC(12, 4),
    total_floor_area         NUMERIC(14, 4),
    floor_area_for_ratio     NUMERIC(14, 4),
    floor_area_ratio         NUMERIC(12, 4),
    structure_code           VARCHAR(5),
    structure_name           VARCHAR(100),
    main_purpose_code        VARCHAR(5),
    main_purpose_name        VARCHAR(100),
    other_purpose            VARCHAR(500),
    household_count          INTEGER,
    family_count             INTEGER,
    unit_count               INTEGER,
    height                   NUMERIC(10, 3),
    ground_floor_count       INTEGER,
    underground_floor_count  INTEGER,
    passenger_elevator_count INTEGER,
    emergency_elevator_count INTEGER,
    parking_count            INTEGER,
    permit_date              DATE,
    construction_start_date  DATE,
    approved_date            DATE,
    created_date             DATE
);

CREATE INDEX idx_register_title_pnu      ON register_title (pnu);
CREATE INDEX idx_register_title_sigungu  ON register_title (sigungu_code);

COMMENT ON TABLE  register_title                          IS '건축물대장 표제부. 건물(동) 하나에 한 줄. 아파트 동, 단독주택, 상가동·관리동도 한 줄씩이다 (파일 title.zip)';
COMMENT ON COLUMN register_title.register_key             IS '대장 관리번호 (mgmBldrgstPk)';
COMMENT ON COLUMN register_title.is_collective            IS '집합건축물이면 TRUE (호별로 소유가 나뉘어 전유부가 있다), 일반건축물이면 FALSE (regstrGbCd 2 / 1)';
COMMENT ON COLUMN register_title.sigungu_code             IS '시군구 코드 5자리 (sigunguCd)';
COMMENT ON COLUMN register_title.legal_dong_code          IS '법정동 코드 뒤 5자리 (bjdongCd)';
COMMENT ON COLUMN register_title.land_type                IS '대지 구분 (platGbCd). 0 대지, 1 산, 2 블록';
COMMENT ON COLUMN register_title.bun                      IS '번 4자리';
COMMENT ON COLUMN register_title.ji                       IS '지 4자리';
COMMENT ON COLUMN register_title.pnu                      IS '필지 고유 번호 19자리. 필지를 가리키지 못하면 NULL (register_recap_title.pnu 와 같은 규칙)';
COMMENT ON COLUMN register_title.lot_address              IS '지번 주소 (platPlc)';
COMMENT ON COLUMN register_title.road_address             IS '도로명 주소 (newPlatPlc)';
COMMENT ON COLUMN register_title.building_name            IS '건물명 (bldNm)';
COMMENT ON COLUMN register_title.special_lot_name         IS '특수지명 (splotNm)';
COMMENT ON COLUMN register_title.block_name               IS '블록 (block)';
COMMENT ON COLUMN register_title.lot_name                 IS '로트 (lot)';
COMMENT ON COLUMN register_title.other_lot_count          IS '외필지 수 (bylotCnt)';
COMMENT ON COLUMN register_title.dong_name                IS '동 이름 (dongNm). 표기가 제각각이다 (101, 101동, 제101동). 없으면 빈 문자열';
COMMENT ON COLUMN register_title.is_main_building         IS '주건축물이면 TRUE, 부속건축물이면 FALSE (mainAtchGbCd 0 / 1)';
COMMENT ON COLUMN register_title.land_area                IS '대지면적 ㎡ (platArea)';
COMMENT ON COLUMN register_title.building_area            IS '건축면적 ㎡ (archArea)';
COMMENT ON COLUMN register_title.building_coverage_ratio  IS '건폐율 % (bcRat)';
COMMENT ON COLUMN register_title.total_floor_area         IS '연면적 ㎡ (totArea)';
COMMENT ON COLUMN register_title.floor_area_for_ratio     IS '용적률 산정 연면적 ㎡ (vlRatEstmTotArea)';
COMMENT ON COLUMN register_title.floor_area_ratio         IS '용적률 % (vlRat)';
COMMENT ON COLUMN register_title.structure_code           IS '구조 코드 (strctCd)';
COMMENT ON COLUMN register_title.structure_name           IS '구조 이름 (strctCdNm)';
COMMENT ON COLUMN register_title.main_purpose_code        IS '주용도 코드 (mainPurpsCd). 01000 단독주택, 02000 공동주택, 14000 업무시설';
COMMENT ON COLUMN register_title.main_purpose_name        IS '주용도 이름 (mainPurpsCdNm)';
COMMENT ON COLUMN register_title.other_purpose            IS '기타용도 (etcPurps). 사람이 적은 글자. 다가구주택·도시형생활주택은 여기에만 적힌다';
COMMENT ON COLUMN register_title.household_count          IS '세대수 (hhldCnt)';
COMMENT ON COLUMN register_title.family_count             IS '가구수 (fmlyCnt). 다가구주택은 여기에 적힌다';
COMMENT ON COLUMN register_title.unit_count               IS '호수 (hoCnt)';
COMMENT ON COLUMN register_title.height                   IS '높이 m (heit)';
COMMENT ON COLUMN register_title.ground_floor_count       IS '지상 층수 (grndFlrCnt)';
COMMENT ON COLUMN register_title.underground_floor_count  IS '지하 층수 (ugrndFlrCnt)';
COMMENT ON COLUMN register_title.passenger_elevator_count IS '승용 승강기 수 (rideUseElvtCnt)';
COMMENT ON COLUMN register_title.emergency_elevator_count IS '비상용 승강기 수 (emgenUseElvtCnt)';
COMMENT ON COLUMN register_title.parking_count            IS '주차대수. 옥내·옥외, 기계식·자주식 대수의 합';
COMMENT ON COLUMN register_title.permit_date              IS '허가일 (pmsDay)';
COMMENT ON COLUMN register_title.construction_start_date  IS '착공일 (stcnsDay)';
COMMENT ON COLUMN register_title.approved_date            IS '사용승인일 (useAprDay)';
COMMENT ON COLUMN register_title.created_date             IS '대장 줄이 만들어진 날 (crtnDay)';

CREATE TABLE register_unit_area (
    id                BIGSERIAL PRIMARY KEY,
    sigungu_code      VARCHAR(5)     NOT NULL,
    pnu               VARCHAR(19)    NOT NULL,
    dong_name         VARCHAR(200)   NOT NULL,
    main_purpose_code VARCHAR(5)     NOT NULL,
    main_purpose_name VARCHAR(100)   NOT NULL,
    exclusive_area    NUMERIC(12, 4) NOT NULL,
    unit_count        INTEGER        NOT NULL,
    supply_area       NUMERIC(12, 2) NOT NULL,
    UNIQUE (pnu, dong_name, main_purpose_code, exclusive_area)
);

CREATE INDEX idx_register_unit_area_sigungu ON register_unit_area (sigungu_code);

COMMENT ON TABLE  register_unit_area                   IS '건축물대장 전유부를 필지·동·용도·전용면적으로 묶은 것. 주거 타입과 평형별 세대수의 재료 (파일 exclusive-area.zip). 주택 호나 오피스텔 호가 있는 필지만 들어 있고, 그 필지의 상가 호도 같이 들어 있다';
COMMENT ON COLUMN register_unit_area.sigungu_code      IS '시군구 코드 5자리';
COMMENT ON COLUMN register_unit_area.pnu               IS '필지 고유 번호 19자리';
COMMENT ON COLUMN register_unit_area.dong_name         IS '동 이름 (dongNm). 없으면 빈 문자열';
COMMENT ON COLUMN register_unit_area.main_purpose_code IS '호의 주용도 코드 (mainPurpsCd). 02001 아파트, 02002 연립주택, 02003 다세대주택, 14202 오피스텔. 호에 전유 줄이 여럿이면 가장 넓은 줄의 것';
COMMENT ON COLUMN register_unit_area.main_purpose_name IS '호의 주용도 이름 (mainPurpsCdNm)';
COMMENT ON COLUMN register_unit_area.exclusive_area    IS '전용면적 ㎡. 호의 전유 줄 면적을 더한 값';
COMMENT ON COLUMN register_unit_area.unit_count        IS '그 전용면적인 호 수';
COMMENT ON COLUMN register_unit_area.supply_area       IS '공급면적 ㎡. 전용면적에 주거공용면적(지상의 계단·복도·승강기 등)을 더한 값의 평균. 대장에 주거공용 구분이 없어 층과 용도 글자로 가린 값이다';

CREATE TABLE register_attached_parcel (
    id            BIGSERIAL PRIMARY KEY,
    register_key  VARCHAR(40) NOT NULL,
    sigungu_code  VARCHAR(5)  NOT NULL,
    pnu           VARCHAR(19) NOT NULL,
    attached_pnu  VARCHAR(19) NOT NULL,
    UNIQUE (register_key, attached_pnu)
);

CREATE INDEX idx_register_attached_parcel_pnu      ON register_attached_parcel (pnu);
CREATE INDEX idx_register_attached_parcel_attached ON register_attached_parcel (attached_pnu);
CREATE INDEX idx_register_attached_parcel_sigungu  ON register_attached_parcel (sigungu_code);

COMMENT ON TABLE  register_attached_parcel              IS '건축물대장 부속지번. 건물이 대표 지번 말고 걸친 다른 필지 하나에 한 줄 (파일 attached-jibun.zip)';
COMMENT ON COLUMN register_attached_parcel.register_key IS '그 건물의 대장 관리번호 (mgmBldrgstPk). register_recap_title 이나 register_title 의 register_key';
COMMENT ON COLUMN register_attached_parcel.sigungu_code IS '대표 지번의 시군구 코드 5자리';
COMMENT ON COLUMN register_attached_parcel.pnu          IS '대표 지번의 필지 고유 번호 19자리';
COMMENT ON COLUMN register_attached_parcel.attached_pnu IS '부속지번의 필지 고유 번호 19자리';
