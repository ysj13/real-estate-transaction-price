-- 지도 마커의 전세가 조회용 색인. 조회 SQL 은 그대로이고 읽는 길만 짧아진다.
-- 전세 거래(월세가 0)만 담고, 가격을 내는 데 쓰는 칸(건물, 전용면적, 계약일, 보증금)을 모두 담아
-- RentTransactionRepository.findAreaPricesInBounds 가 테이블을 읽지 않고 색인만 읽게 한다.
-- 이유: 화면 안 건물이 수천 개면 V31 의 idx_rent_building_area 로는 보증금과 계약일을 읽으러 테이블에 다시 가야 해서
-- 전월세 거래 테이블 전체(573만 줄)를 훑는 쪽이 골라졌다.
-- 매매 쪽에는 같은 모양의 색인을 두지 않는다. 매매 테이블은 전월세의 4분의 1 크기라 넣어 봐도 조회 시간이 같았다.
CREATE INDEX idx_rent_jeonse_price ON rent_transaction (building_id, exclusive_area, deal_date) INCLUDE (deposit)
    WHERE monthly_rent = 0;
