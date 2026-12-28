-- 건물에 실거래 단지명을 둔다. 대장에 건물명이 없는 건물(연립·다세대의 절반 가까이)도 이름으로 보이고 찾게 하려는 것이다.
-- name 은 대장의 값 그대로 두고, 실거래에서 온 이름은 trade_name 에 따로 둔다.
-- 보여 주는 이름(display_name)은 대장 이름이고 없으면 실거래 단지명이다. 이 규칙은 여기 한 곳에만 있다.

ALTER TABLE building ADD COLUMN trade_name VARCHAR(100);
ALTER TABLE building ADD COLUMN display_name VARCHAR(200) GENERATED ALWAYS AS (coalesce(name, trade_name)) STORED;

COMMENT ON COLUMN building.trade_name   IS '실거래 단지명. 이 건물에 붙은 매매·전월세 거래에 가장 많이 나온 단지명이고, 건수가 같으면 가나다순으로 앞선 이름. 거래를 반영할 때 고친다. 붙은 거래가 없으면 비어 있다';
COMMENT ON COLUMN building.display_name IS '보여 주는 이름. 대장 건물명(name)이고 없으면 실거래 단지명(trade_name). 둘 다 없으면 비어 있다. 저절로 계산된다';

-- 이미 들어 있는 거래로 채운다. 그 뒤로는 거래를 반영하는 묶음마다 그 묶음이 건드린 건물만 고친다.
UPDATE building b
SET trade_name = top.complex_name
FROM (
    SELECT DISTINCT ON (building_id) building_id, complex_name
    FROM (
        SELECT building_id, complex_name, count(*) AS trade_count
        FROM (
            SELECT building_id, complex_name FROM sale_transaction
            UNION ALL
            SELECT building_id, complex_name FROM rent_transaction
        ) trade
        WHERE building_id IS NOT NULL AND complex_name IS NOT NULL
        GROUP BY building_id, complex_name
    ) counted
    ORDER BY building_id, trade_count DESC, complex_name
) top
WHERE top.building_id = b.id;
