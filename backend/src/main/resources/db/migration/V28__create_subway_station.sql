-- 지하철역. 국가철도공단의 "전국도시철도역사정보표준데이터" 파일을 받은 그대로 담는다.
-- 한 줄은 역 하나의 노선 하나다. 환승역은 노선마다 줄이 있고 좌표도 노선마다 조금씩 다르다.
-- 건물과의 거리는 조회할 때 좌표로 계산한다 (건물마다 미리 계산해 두지 않는다).

CREATE TABLE subway_station (
    id             BIGSERIAL PRIMARY KEY,
    station_number VARCHAR(20),
    station_name   VARCHAR(100) NOT NULL,
    line_number    VARCHAR(20),
    line_name      VARCHAR(100),
    transfer_type  VARCHAR(50),
    latitude       NUMERIC(10, 7),
    longitude      NUMERIC(10, 7),
    operator_name  VARCHAR(100),
    road_address   VARCHAR(300),
    base_date      VARCHAR(20)
);

CREATE INDEX idx_subway_station_lat_lng ON subway_station (latitude, longitude);

COMMENT ON TABLE subway_station IS '지하철역. 전국도시철도역사정보표준데이터를 받은 그대로. 한 줄은 역 하나의 노선 하나';
COMMENT ON COLUMN subway_station.station_number IS '역번호';
COMMENT ON COLUMN subway_station.station_name   IS '역사명. 같은 역이 노선마다 한 줄씩 있다';
COMMENT ON COLUMN subway_station.line_number    IS '노선번호';
COMMENT ON COLUMN subway_station.line_name      IS '노선명, 받은 그대로. 같은 노선이 운영기관마다 다르게 적혀 있기도 하다';
COMMENT ON COLUMN subway_station.transfer_type  IS '환승역구분';
COMMENT ON COLUMN subway_station.latitude       IS '역위도 (WGS84). 소수 일곱 자리로 반올림';
COMMENT ON COLUMN subway_station.longitude      IS '역경도 (WGS84). 소수 일곱 자리로 반올림';
COMMENT ON COLUMN subway_station.operator_name  IS '운영기관명';
COMMENT ON COLUMN subway_station.road_address   IS '역사도로명주소';
COMMENT ON COLUMN subway_station.base_date      IS '데이터기준일자, 받은 그대로. 날짜 글자인 줄과 엑셀 날짜 번호인 줄이 섞여 있다';
