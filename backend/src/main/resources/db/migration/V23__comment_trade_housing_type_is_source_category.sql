-- 거래를 건물에 붙이는 규칙이 바뀌어 칸 설명을 맞춘다. 자료는 바꾸지 않는다.
--  - 거래는 필지 번호로 건물을 찾는다. 그 필지에 건물이 하나면 그 건물이고, 여럿이면 거래의 주거 형태와 같은 건물이다.
--  - 건물의 주거 형태는 건축물대장이, 거래의 주거 형태는 받은 API 가 정해서 둘이 다를 수 있다.
COMMENT ON TABLE  building_parcel               IS '건물에 속한 필지. 거래의 필지 번호로 건물을 찾는 표. 필지가 하나인 건물도 모두 들어 있다';
COMMENT ON COLUMN sale_transaction.housing_type IS '거래를 받은 API 의 주거 형태. APT 아파트, ROW 연립·다세대, OFFI 오피스텔. 붙은 건물의 주거 형태(building.housing_type)와 다를 수 있다';
COMMENT ON COLUMN sale_transaction.building_id  IS '붙은 건물. 거래의 필지에 건물이 하나면 그 건물, 여럿이면 주거 형태가 같은 건물. 찾지 못하면 NULL';
