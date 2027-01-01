-- V31 의 전월세 색인 idx_rent_building_area (building_id, exclusive_area) 를 지운다.
-- 이유: 같은 두 칸으로 시작하는 V35 의 idx_rent_jeonse_price(전세)와 V36 의 idx_rent_monthly_price(월세)가 생긴 뒤로
-- 지도 마커 조회는 그 둘만 읽고, 건물의 전월세 목록은 idx_rent_building_date 를 읽어서 이 색인을 읽는 조회가 없다.
-- 지운 상태에서도 세 조회의 실행 계획이 같았다. 거래를 넣고 지울 때마다 고쳐 쓰던 173MB 가 줄어든다.
-- 매매의 idx_sale_building_area 는 마커 조회가 읽으므로 그대로 둔다.
DROP INDEX idx_rent_building_area;
