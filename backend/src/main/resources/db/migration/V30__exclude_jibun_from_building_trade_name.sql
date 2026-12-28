-- 실거래 자료는 단지명이 없는 건물의 단지명 자리에 지번을 적어 둔다 ("(46-1517)", "146-7").
-- 그런 거래는 단지명이 없는 거래로 보고 실거래 단지명을 셀 때 뺀다. 거래의 complex_name 은 받은 그대로 둔다.
-- 견주는 것은 그 거래의 단지명과 지번이다 (지번 그대로이거나 지번을 괄호로 싼 것). 글자의 꼴로 거르지 않는다.

COMMENT ON COLUMN building.trade_name IS '실거래 단지명. 이 건물에 붙은 매매·전월세 거래에 가장 많이 나온 단지명이고, 건수가 같으면 가나다순으로 앞선 이름. 단지명 자리에 그 거래의 지번이 적힌 거래는 세지 않는다. 거래를 반영할 때 고친다. 셀 거래가 없으면 비어 있다';

UPDATE building b
SET trade_name = (
    SELECT trade.complex_name
    FROM (
        SELECT building_id, complex_name, jibun FROM sale_transaction
        UNION ALL
        SELECT building_id, complex_name, jibun FROM rent_transaction
    ) trade
    WHERE trade.building_id = b.id
      AND trade.complex_name IS NOT NULL
      AND trade.complex_name IS DISTINCT FROM trade.jibun
      AND trade.complex_name IS DISTINCT FROM '(' || trade.jibun || ')'
    GROUP BY trade.complex_name
    ORDER BY count(*) DESC, trade.complex_name
    LIMIT 1)
WHERE b.trade_name IS NOT NULL;
