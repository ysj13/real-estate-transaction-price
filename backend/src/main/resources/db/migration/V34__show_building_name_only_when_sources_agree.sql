-- 건물 이름은 출처가 넷이다: 총괄표제부, 표제부, 도로명주소 건물DB, 실거래 단지명. 출처마다 오타나 다른 이름이 섞여 있다.
-- 출처 가운데 서로 맞는 이름이 한 쌍이라도 있을 때만 이름을 보여 주고, 없으면 비운다 (화면은 법정동 + 지번으로 적는다).
-- "맞는다"는 빈칸을 빼고 한 이름이 다른 이름 안에 들어 있는 것이다 (예: "태평" 과 "태평아파트").
-- 실거래 단지명은 이제 혼자서는 보이지 않고, 다른 출처의 이름이 맞는지 견주는 데만 쓴다.
-- 출처별 이름은 건물을 만들 때 채운다 (BuildingStore). 이 파일을 적용한 뒤 건물을 다시 만들어야 이름이 보인다.

ALTER TABLE building ADD COLUMN recap_title_name  VARCHAR(200);
ALTER TABLE building ADD COLUMN title_name        VARCHAR(200);
ALTER TABLE building ADD COLUMN road_address_name VARCHAR(200);

COMMENT ON COLUMN building.recap_title_name  IS '총괄표제부 건물명. 총괄표제부가 여럿이면 연면적이 가장 큰 줄의 이름';
COMMENT ON COLUMN building.title_name        IS '표제부 건물명. 그 주거 형태의 호가 있는 동의 표제부에 가장 많이 적힌 이름';
COMMENT ON COLUMN building.road_address_name IS '도로명주소 건물명. 대표 필지의 도로명주소 건물DB 줄에 가장 많이 적힌 시군구용 건물명';
COMMENT ON COLUMN building.name IS '대장·주소의 건물명. 총괄표제부, 표제부, 도로명주소 순으로 있는 것. 표제부 이름이 도로명주소 건물명으로 시작하고 더 길면 도로명주소 건물명';

CREATE FUNCTION names_overlap(first_name text, second_name text) RETURNS boolean
    LANGUAGE sql IMMUTABLE PARALLEL SAFE
    RETURN coalesce(
        replace(first_name, ' ', '') <> '' AND replace(second_name, ' ', '') <> ''
        AND (position(replace(first_name, ' ', '') in replace(second_name, ' ', '')) > 0
             OR position(replace(second_name, ' ', '') in replace(first_name, ' ', '')) > 0),
        false);

COMMENT ON FUNCTION names_overlap(text, text) IS '두 이름이 맞는지. 빈칸을 빼고 한 이름이 다른 이름 안에 들어 있으면 true. 어느 한쪽이 없으면 false';

DROP INDEX idx_building_display_name_bigram;
ALTER TABLE building DROP COLUMN display_name;
ALTER TABLE building ADD COLUMN display_name VARCHAR(200) GENERATED ALWAYS AS (
    CASE WHEN names_overlap(recap_title_name, title_name) OR names_overlap(recap_title_name, road_address_name)
              OR names_overlap(recap_title_name, trade_name) OR names_overlap(title_name, road_address_name)
              OR names_overlap(title_name, trade_name) OR names_overlap(road_address_name, trade_name)
         THEN name END
) STORED;

COMMENT ON COLUMN building.display_name IS '보여 주는 이름. 출처 넷(총괄표제부, 표제부, 도로명주소, 실거래 단지명) 가운데 맞는 이름이 한 쌍이라도 있으면 대장·주소의 건물명(name)이고, 맞는 쌍이 없으면 비어 있다. 저절로 계산된다';

CREATE INDEX idx_building_display_name_bigram ON building USING gin (name_bigrams(replace(display_name, ' ', '')));
