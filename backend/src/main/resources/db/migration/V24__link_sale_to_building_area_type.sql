-- 거래를 건물의 평형(building_area_type)에 직접 연결한다.
-- 지금까지는 거래와 평형 사이에 연결이 없어서, 평형대별 집계를 할 때마다 평형 한 줄마다 전용면적이 가까운 거래를 찾았다.
-- 거래를 넣을 때 건물을 찾는 것처럼 평형도 그때 찾아 적어 두고, 집계는 이 연결을 따라가기만 한다.
-- 칸은 비어 있는 채로 만든다. 값은 거래 다시 반영(POST /api/admin/collection/reapply)이 채운다.

ALTER TABLE sale_transaction
    ADD COLUMN building_area_type_id BIGINT REFERENCES building_area_type (id) ON DELETE SET NULL;

CREATE INDEX idx_sale_building_area_type ON sale_transaction (building_area_type_id);

COMMENT ON COLUMN sale_transaction.building_area_type_id IS
    '이 거래가 속한 평형. 붙은 건물(building_id)의 평형 가운데 전용면적이 거래와 1㎡ 미만으로 다른 것 중 가장 가까운 것이다. '
    '건물에 붙지 못했거나 그런 평형이 없으면 NULL. 평형은 건축물대장을 다시 넣을 때 새로 만들어지므로, 그 뒤에는 거래를 다시 반영해야 채워진다';
