-- 테이블과 컬럼에 설명을 단다. 괄호 안은 실거래가 상세 자료 API의 필드 이름이다.

COMMENT ON TABLE building IS '건물(단지). 아파트는 단지 전체가 한 행';

COMMENT ON COLUMN building.id                IS '건물 ID';
COMMENT ON COLUMN building.housing_type      IS '주택 유형. 지금은 전부 APT';
COMMENT ON COLUMN building.source_seq        IS '단지 일련번호 (aptSeq)';
COMMENT ON COLUMN building.sgg_cd            IS '법정동 시군구 코드 (sggCd)';
COMMENT ON COLUMN building.umd_cd            IS '법정동 읍면동 코드 (umdCd)';
COMMENT ON COLUMN building.umd_nm            IS '법정동 이름 (umdNm)';
COMMENT ON COLUMN building.jibun             IS '지번 (jibun)';
COMMENT ON COLUMN building.road_address      IS '도로명 주소. 도로명과 건물 본번·부번을 화면 표시용으로 조합';
COMMENT ON COLUMN building.name              IS '단지 이름 (aptNm)';
COMMENT ON COLUMN building.build_year        IS '건축 연도 (buildYear)';
COMMENT ON COLUMN building.land_cd           IS '법정동 지번 코드 (landCd)';
COMMENT ON COLUMN building.bonbun            IS '법정동 본번 (bonbun)';
COMMENT ON COLUMN building.bubun             IS '법정동 부번 (bubun)';
COMMENT ON COLUMN building.road_nm           IS '도로명 (roadNm)';
COMMENT ON COLUMN building.road_nm_sgg_cd    IS '도로명 시군구 코드 (roadNmSggCd)';
COMMENT ON COLUMN building.road_nm_cd        IS '도로명 코드 (roadNmCd)';
COMMENT ON COLUMN building.road_nm_seq       IS '도로명 일련번호 코드 (roadNmSeq)';
COMMENT ON COLUMN building.road_nmb_cd       IS '도로명 지상지하 코드 (roadNmbCd)';
COMMENT ON COLUMN building.road_nm_bonbun    IS '도로명 건물 본번 (roadNmBonbun)';
COMMENT ON COLUMN building.road_nm_bubun     IS '도로명 건물 부번 (roadNmBubun)';
COMMENT ON COLUMN building.is_land_leasehold IS '토지임대부 아파트 여부 (landLeaseholdGbn)';

COMMENT ON TABLE sale_transaction IS '매매 실거래. 거래 고유 번호가 없어 (sgg_cd, deal_ym) 단위로 지우고 다시 넣는다';

COMMENT ON COLUMN sale_transaction.id              IS '거래 ID';
COMMENT ON COLUMN sale_transaction.building_id     IS '건물 ID (building.id)';
COMMENT ON COLUMN sale_transaction.sgg_cd          IS '법정동 시군구 코드 (sggCd)';
COMMENT ON COLUMN sale_transaction.deal_ym         IS '수집할 때 요청한 계약년월 YYYYMM (DEAL_YMD)';
COMMENT ON COLUMN sale_transaction.deal_date       IS '계약일 (dealYear, dealMonth, dealDay)';
COMMENT ON COLUMN sale_transaction.deal_amount     IS '거래 금액, 만원 단위 (dealAmount)';
COMMENT ON COLUMN sale_transaction.exclusive_area  IS '전용면적, 제곱미터 (excluUseAr)';
COMMENT ON COLUMN sale_transaction.floor           IS '층 (floor)';
COMMENT ON COLUMN sale_transaction.dong            IS '아파트 동 (aptDong)';
COMMENT ON COLUMN sale_transaction.deal_type       IS '거래 유형. 중개거래 또는 직거래 (dealingGbn)';
COMMENT ON COLUMN sale_transaction.is_canceled     IS '해제 여부 (cdealType)';
COMMENT ON COLUMN sale_transaction.canceled_date   IS '해제 사유 발생일 (cdealDay)';
COMMENT ON COLUMN sale_transaction.registered_date IS '등기일 (rgstDate)';
COMMENT ON COLUMN sale_transaction.collected_at    IS '수집 시각';
COMMENT ON COLUMN sale_transaction.seller_type     IS '매도자 구분. 개인, 법인, 공공기관, 기타 (slerGbn)';
COMMENT ON COLUMN sale_transaction.buyer_type      IS '매수자 구분. 개인, 법인, 공공기관, 기타 (buyerGbn)';
COMMENT ON COLUMN sale_transaction.agent_sgg_nm    IS '중개사 소재지 시군구 이름 (estateAgentSggNm)';
