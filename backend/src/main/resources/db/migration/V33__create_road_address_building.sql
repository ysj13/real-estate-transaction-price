-- 도로명주소 건물. 행정안전부 주소기반산업지원서비스의 "건물DB" 전체분을 받은 그대로 담는다.
-- 한 줄은 건물(동) 하나다. 단지형 아파트는 동마다 줄이 있고, 시군구가 적은 단지 이름(시군구용 건물명)이 줄마다 같이 적혀 있다.
-- 건물 이름을 정할 때 읽는다 (BuildingStore). 건물과는 필지 번호로 잇는다.

CREATE TABLE road_address_building (
    id                         BIGSERIAL PRIMARY KEY,
    building_management_number VARCHAR(25) NOT NULL,
    sigungu_code               VARCHAR(5)  NOT NULL,
    pnu                        VARCHAR(19) NOT NULL,
    register_building_name     VARCHAR(200),
    detail_building_name       VARCHAR(200),
    sigungu_building_name      VARCHAR(200),
    is_apartment_house         BOOLEAN     NOT NULL
);

CREATE INDEX idx_road_address_building_pnu ON road_address_building (pnu);
CREATE INDEX idx_road_address_building_sigungu ON road_address_building (sigungu_code);

COMMENT ON TABLE road_address_building IS '도로명주소 건물. 주소기반산업지원서비스 건물DB 전체분을 받은 그대로. 한 줄은 건물(동) 하나';
COMMENT ON COLUMN road_address_building.building_management_number IS '건물관리번호';
COMMENT ON COLUMN road_address_building.sigungu_code               IS '법정동코드의 앞 다섯 자리';
COMMENT ON COLUMN road_address_building.pnu                        IS '필지 번호. 법정동코드 + 산여부(0 이면 1, 1 이면 2) + 지번본번 네 자리 + 지번부번 네 자리. 그 건물의 대표 지번이다';
COMMENT ON COLUMN road_address_building.register_building_name     IS '건축물대장 건물명';
COMMENT ON COLUMN road_address_building.detail_building_name       IS '상세건물명. 동 이름이 적힌다 (예: 301동)';
COMMENT ON COLUMN road_address_building.sigungu_building_name      IS '시군구용 건물명. 단지 전체의 이름이 적힌다';
COMMENT ON COLUMN road_address_building.is_apartment_house         IS '공동주택여부. 오피스텔은 공동주택이 아니라 false 다';
