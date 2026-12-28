-- 건물 이름 검색 색인을 글자 두 개 조각으로 바꾼다.
-- 세 개 조각(pg_trgm)은 검색어가 세 글자 이상일 때만 쓰이는데, 한글 이름은 "자이", "대치" 처럼 두 글자로 찾는 일이 많다.
-- 두 개 조각 색인은 두 글자부터 쓰이고 세 글자 이상에도 쓰이므로 세 개 조각 색인과 확장은 뺀다.

-- 이름을 소문자로 바꾸고 이웃한 두 글자씩 잘라 모은다 ("래미안" -> {래미, 미안}). 한 글자 이하나 NULL 이면 빈 배열이다.
CREATE FUNCTION name_bigrams(name text) RETURNS text[]
    LANGUAGE sql IMMUTABLE PARALLEL SAFE
AS $$
    SELECT coalesce(array_agg(DISTINCT substr(lower(name), position, 2)), '{}')
    FROM generate_series(1, length(name) - 1) AS position
$$;
COMMENT ON FUNCTION name_bigrams(text) IS '이름을 소문자로 바꿔 이웃한 두 글자씩 자른 조각들. 건물 이름 검색 색인(idx_building_display_name_bigram)과 그 조회가 같이 쓴다';

-- 띄어쓰기를 뺀 이름의 조각으로 찾는 BuildingRepository.searchBuildings 의 조건과 같은 식이어야 쓰인다.
CREATE INDEX idx_building_display_name_bigram ON building USING gin (name_bigrams(replace(display_name, ' ', '')));

DROP INDEX idx_building_display_name_trigram;
DROP EXTENSION pg_trgm;
