-- 채우는 코드도 읽는 코드도 없는 것을 지운다.
--  - region_boundary: 강남구 단계에서 손으로 넣은 지역 경계 16줄. 지역 경계를 그리던 화면과 API 는 이미 없다.
--  - building.is_mixed_use: 채우는 코드가 없어 강남구 단계에 넣은 21개만 true 였고, 화면도 쓰지 않는다.
-- 지우기 전 자료는 data/backup/20261223_building_region_boundary_before_unused_cleanup.sql.gz 에 있다.

DROP TABLE region_boundary;

ALTER TABLE building DROP COLUMN is_mixed_use;
