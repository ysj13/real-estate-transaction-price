-- 지도 화면 범위 조회용 색인.
-- 위도로 띠를 찾고 같은 색인 안에서 경도로 거른다 (where latitude between ? and ? and longitude between ? and ?).
CREATE INDEX idx_building_map_lat_lng ON building_map (latitude, longitude);
