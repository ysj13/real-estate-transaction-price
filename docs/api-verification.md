# 아파트 매매 실거래가 상세 자료 API 검증 기록

기술문서와 실제 응답(2015년 12월 종로구, 49건)으로 확인한 내용입니다.

## 요청

- 엔드포인트: `https://apis.data.go.kr/1613000/RTMSDataSvcAptTradeDev/getRTMSDataSvcAptTradeDev`
- 파라미터: `serviceKey`, `LAWD_CD`(법정동코드 앞 5자리), `DEAL_YMD`(계약년월 6자리), `pageNo`, `numOfRows`
- 응답 형식: XML / 갱신 주기: 일 1회 / 초당 최대 30건
- 성공 코드 `000`. 주요 오류: `03` 데이터 없음, `22` 일일 호출 한도 초과, `30` 등록되지 않은 키

## 확인된 응답 특성

- 거래 고유 ID가 없음 → 시군구 + 계약월 단위로 전체 교체(delete 후 insert)
- 빈 값은 공백 한 칸으로 옴 → trim 후 NULL 처리
- `dealAmount`는 쉼표가 든 문자열(만원 단위), `excluUseAr`는 소수 4자리까지
- `aptSeq`는 `11110-2417` 형식, `sggCd` + `umdCd` = 법정동코드 10자리
- 필수 항목: `sggCd`, `umdCd`, `umdNm`, `aptNm`, `dealYear`, `dealMonth`, `dealDay`, `dealAmount`, `aptSeq`
- 기본 자료 API(`RTMSDataSvcAptTrade`)의 20개 필드는 상세 자료에 모두 포함됨

## 아직 확인되지 않은 것

- `cdealType`, `cdealDay`, `rgstDate`의 실제 값과 날짜 형식 (명세상 크기 8)
- `dealingGbn`, `aptDong`의 실제 값
- 자곡동의 `umdCd`
- 기술문서 샘플에서 `umdCd`와 `umdNm` 값이 서로 바뀌어 있음 (실제 응답은 정상)

## 스키마 초안

```sql
CREATE TABLE building (
    id           BIGSERIAL PRIMARY KEY,
    housing_type VARCHAR(20)  NOT NULL DEFAULT 'APT',
    source_seq   VARCHAR(30)  NOT NULL,      -- aptSeq
    sgg_cd       CHAR(5)      NOT NULL,
    umd_cd       CHAR(5)      NOT NULL,
    umd_nm       VARCHAR(60)  NOT NULL,
    jibun        VARCHAR(20),
    road_address VARCHAR(100),
    name         VARCHAR(100) NOT NULL,
    build_year   SMALLINT,
    UNIQUE (housing_type, source_seq)
);
CREATE INDEX idx_building_region ON building (sgg_cd, umd_cd);

CREATE TABLE sale_transaction (
    id              BIGSERIAL PRIMARY KEY,
    building_id      BIGINT       NOT NULL REFERENCES building(id),
    sgg_cd          CHAR(5)      NOT NULL,
    deal_ym         CHAR(6)      NOT NULL,   -- 월별 전체 교체 기준
    deal_date       DATE         NOT NULL,
    deal_amount     INT          NOT NULL,   -- 만원
    exclusive_area  NUMERIC(9,4),
    floor           SMALLINT,
    dong            VARCHAR(400),
    deal_type       VARCHAR(20),
    is_canceled     BOOLEAN      NOT NULL DEFAULT false,
    canceled_date   DATE,
    registered_date DATE,
    collected_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_sale_building_date ON sale_transaction (building_id, deal_date DESC);
CREATE INDEX idx_sale_sync ON sale_transaction (sgg_cd, deal_ym);
```
