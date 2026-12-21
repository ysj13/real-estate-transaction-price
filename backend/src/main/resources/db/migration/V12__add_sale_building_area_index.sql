-- 단지의 전용면적별 조회용. 지역 요약에서 대장의 평형을 실거래 전용면적에 맞출 때와 단지의 전용면적 목록을 뽑을 때 쓴다.
CREATE INDEX idx_sale_building_area ON sale_transaction (building_id, exclusive_area);
