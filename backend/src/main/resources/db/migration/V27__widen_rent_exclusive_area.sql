-- 전월세 원본에는 전용면적이 599958 처럼 잘못 적힌 거래가 드물게 있다 (수집 중 확인: 1000㎡ 이상 10건).
-- 받은 값을 고치거나 버리지 않고 그대로 담을 수 있게 자릿수를 넓힌다. 그런 거래는 맞는 평형이 없어 평형에 붙지 않는다.
ALTER TABLE rent_transaction ALTER COLUMN exclusive_area TYPE NUMERIC(12, 4);

COMMENT ON COLUMN rent_transaction.exclusive_area IS '전용면적 (㎡), 받은 그대로. 원본에 잘못 적힌 큰 값이 드물게 있다';
