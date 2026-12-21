-- 건축물대장의 건폐율을 단지에 둔다. 용적률(floor_area_ratio)과 같은 자리수.
ALTER TABLE building ADD COLUMN building_coverage_ratio NUMERIC(7,2);
COMMENT ON COLUMN building.building_coverage_ratio IS '건폐율, % (건축물대장 bcRat)';
