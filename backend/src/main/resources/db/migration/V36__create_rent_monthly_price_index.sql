-- 지도 마커의 월세 조회용 색인. V35 의 전세용 색인(idx_rent_jeonse_price)과 짝이다.
-- 월세 거래(월세가 0 보다 큼)만 담고, 가장 최근 계약을 고르고 값을 적는 데 쓰는 칸(건물, 전용면적, 계약일, 보증금, 월세, 번호)을 모두 담아
-- RentTransactionRepository.findMonthlyRentsInBounds 가 테이블을 읽지 않고 색인만 읽게 한다.
CREATE INDEX idx_rent_monthly_price ON rent_transaction (building_id, exclusive_area, deal_date) INCLUDE (deposit, monthly_rent, id)
    WHERE monthly_rent > 0;
