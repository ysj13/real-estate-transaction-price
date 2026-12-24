-- 단독·다가구를 다루지 않기로 해서 그 건물을 지운다.
--  - 실거래의 지번이 가려져 와서 거래를 건물에 붙일 수 없고, 화면에서도 보여 주지 않는다.
--  - 건물의 필지(building_parcel)와 평형(building_area_type)은 건물과 같이 지워진다.
--  - 대장 원본(register_*)은 그대로 둔다. 건물 적재(BuildingLoader)가 단독·다가구를 더는 만들지 않는다.
DELETE FROM building WHERE housing_type = 'DET';

COMMENT ON COLUMN building.housing_type         IS '주거 형태. APT 아파트, ROW 연립·다세대, OFFI 오피스텔';
COMMENT ON COLUMN building.name                 IS '건물명 (대장 bldNm). 대표 필지의 총괄표제부 건물명, 없으면 그 주거 형태 동의 표제부에서 가장 흔한 이름. 비어 있는 건물이 있다';
COMMENT ON COLUMN building.household_count      IS '세대수. 대장 전유부에서 그 주거 형태인 호의 수';
COMMENT ON COLUMN sale_transaction.housing_type IS '주거 형태. APT 아파트, ROW 연립·다세대, OFFI 오피스텔';
