-- 법정동. 공공데이터포털의 "국토교통부_전국 법정동" 파일을 받은 그대로 담는다.
-- 시도, 시군구, 읍면동, 리가 모두 한 줄씩이다. 파일에는 지금 쓰는 법정동만 있다 (없어진 법정동은 없다).
-- 이유: 시군구 이름이 collection_target 에 손으로 적은 수도권 83개뿐이고 법정동 이름은 건물·거래에 글자로만 있어서,
-- 전국으로 넓히면 이름과 코드를 읽어 올 한 곳이 필요하다.
-- 법정동코드 10자리를 건물(building)과 같은 모양으로 앞 5자리와 뒤 5자리로 나눠 담는다.

CREATE TABLE legal_dong (
    sigungu_code         VARCHAR(5)  NOT NULL,
    legal_dong_code      VARCHAR(5)  NOT NULL,
    sido_name            VARCHAR(40) NOT NULL,
    sigungu_name         VARCHAR(40),
    sigungu_display_name VARCHAR(40),
    eup_myeon_dong_name  VARCHAR(40),
    ri_name              VARCHAR(40),
    sequence_number      INTEGER,
    created_date         DATE,
    PRIMARY KEY (sigungu_code, legal_dong_code)
);

COMMENT ON TABLE legal_dong IS '법정동. 국토교통부_전국 법정동 파일을 받은 그대로. 시도·시군구·읍면동·리가 모두 한 줄씩이고 지금 쓰는 것만 있다';
COMMENT ON COLUMN legal_dong.sigungu_code         IS '법정동코드의 앞 5자리 (시군구 코드). 시도 줄은 시도 2자리 뒤가 000 이다 (서울특별시 11000)';
COMMENT ON COLUMN legal_dong.legal_dong_code      IS '법정동코드의 뒤 5자리. 시도 줄과 시군구 줄은 00000 이다';
COMMENT ON COLUMN legal_dong.sido_name            IS '시도명';
COMMENT ON COLUMN legal_dong.sigungu_name         IS '시군구명, 받은 그대로. 구가 있는 시의 구는 붙여 적혀 있다 (수원시장안구). 시도 줄은 NULL';
COMMENT ON COLUMN legal_dong.sigungu_display_name IS '보여 주는 시군구 이름. 같은 시도에 이 이름의 앞부분과 이름이 같은 시군구가 있으면 그 뒤를 띄운다 (수원시장안구 → 수원시 장안구), 없으면 시군구명과 같다. 적재할 때 계산한다. 시도 줄은 NULL';
COMMENT ON COLUMN legal_dong.eup_myeon_dong_name  IS '읍면동명. 시도 줄과 시군구 줄은 NULL';
COMMENT ON COLUMN legal_dong.ri_name              IS '리명. 리가 아니면 NULL';
COMMENT ON COLUMN legal_dong.sequence_number      IS '순번, 받은 그대로';
COMMENT ON COLUMN legal_dong.created_date         IS '생성일자';
