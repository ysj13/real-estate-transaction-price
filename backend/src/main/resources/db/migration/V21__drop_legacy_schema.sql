-- 옛 설계의 테이블 9개를 지운다. V20 에서 새 건물과 견주어 보려고 legacy 스키마로 옮겨 둔 것이고, 견주기가 끝났다.
-- 코드는 이 스키마를 읽지 않고, 다른 스키마에서 기대는 것(외래 키, 기본값, 뷰)도 없다.
-- 지우기 전 자료는 data/backup/old-design-tables-20261224.dump 에 있다 (pg_dump 사용자 지정 형식, 9개 테이블).

DROP SCHEMA legacy CASCADE;
