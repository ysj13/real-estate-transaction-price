-- 공공 API 약어로 된 컬럼 이름을 풀어 쓴다. 이름만 바꾸며 데이터, 인덱스, 컬럼 설명은 그대로 남는다.
--   sgg → sigungu (시군구), umd → legal_dong (법정동), ym → year_month (연월), cd → code, nm → name

ALTER TABLE building RENAME COLUMN sgg_cd TO sigungu_code;
ALTER TABLE building RENAME COLUMN umd_cd TO legal_dong_code;
ALTER TABLE building RENAME COLUMN umd_nm TO legal_dong_name;

ALTER TABLE sale_transaction RENAME COLUMN sgg_cd       TO sigungu_code;
ALTER TABLE sale_transaction RENAME COLUMN deal_ym      TO deal_year_month;
ALTER TABLE sale_transaction RENAME COLUMN agent_sgg_nm TO agent_sigungu_name;
