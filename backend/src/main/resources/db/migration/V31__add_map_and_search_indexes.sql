-- 지도와 검색 조회용 색인 세 개. 조회 SQL 은 그대로이고 읽는 길만 짧아진다.

-- 건물의 전용면적별 전월세 조회용. 지도 마커의 전세가를 낼 때 화면 안 건물의 거래만 골라 읽는다
-- (매매 쪽에는 같은 모양의 idx_sale_building_area 가 있다).
CREATE INDEX idx_rent_building_area ON rent_transaction (building_id, exclusive_area);

-- 건물 이름 검색용. 글자 세 개씩 묶은 조각으로 찾으므로 검색어가 세 글자 이상일 때 쓰인다 (그보다 짧으면 건물을 전부 훑는다).
-- 띄어쓰기를 뺀 이름으로 찾는 BuildingRepository.searchBuildings 의 조건과 같은 식이어야 쓰인다.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE INDEX idx_building_display_name_trigram ON building USING gin (replace(display_name, ' ', '') gin_trgm_ops);

-- 법정동별 건물 집계용 (지역 요약과 지역 이름 검색). 집계에 쓰는 칸을 색인에 같이 담아 넓은 건물 테이블을 읽지 않게 한다.
-- 좌표가 있는 건물만 세므로 그 건물만 담는다.
CREATE INDEX idx_building_region_aggregate ON building (housing_type, sigungu_code, legal_dong_code)
    INCLUDE (legal_dong_name, latitude, longitude) WHERE latitude IS NOT NULL;
