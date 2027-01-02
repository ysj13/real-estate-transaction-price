-- 수집 대상의 이름 칸을 지운다.
-- 이름은 건물 적재가 대지위치에서 시군구 부분을 떼는 데만 썼는데, 이제 법정동 이름을 법정동(legal_dong)에서 코드로 찾는다.
-- 시군구 이름이 필요하면 legal_dong 에서 같은 시군구 코드의 줄(legal_dong_code = '00000')을 읽는다.
ALTER TABLE collection_target DROP COLUMN name;

COMMENT ON TABLE collection_target IS '수집 대상 시군구. 이름은 법정동(legal_dong)에 있다';
