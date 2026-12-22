-- K-apt 자료실에 매주 올라오는 "단지 기본정보" 엑셀 파일에서 받은 값. API 로 받은 값과 섞지 않고 따로 둔다.
-- 건물의 빈 항목을 채울 때는 파일 값을 먼저 쓰고, 파일에 없으면 API 값을 쓴다.
ALTER TABLE kapt_complex
    ADD COLUMN file_household_count INTEGER,
    ADD COLUMN file_dong_count      INTEGER,
    ADD COLUMN file_approved_date   DATE,
    ADD COLUMN file_parking_count   INTEGER,
    ADD COLUMN file_date            DATE;

COMMENT ON COLUMN kapt_complex.file_household_count IS '파일의 세대수';
COMMENT ON COLUMN kapt_complex.file_dong_count      IS '파일의 동수';
COMMENT ON COLUMN kapt_complex.file_approved_date   IS '파일의 사용승인일';
COMMENT ON COLUMN kapt_complex.file_parking_count   IS '파일의 총주차대수';
COMMENT ON COLUMN kapt_complex.file_date            IS '파일을 뽑은 날. 파일 이름 앞 8자리';
COMMENT ON TABLE  kapt_complex                      IS 'K-apt 단지. 목록·기본정보·상세정보 API 와 자료실 파일에서 받은 값';
