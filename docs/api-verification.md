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

## 스키마와 필드 매핑

스키마는 `backend/src/main/resources/db/migration`의 Flyway 파일이 기준입니다.
API 응답 필드 32개를 모두 저장합니다.

### building (건물)

| 컬럼 | API 필드 | 비고 |
|---|---|---|
| `source_seq` | `aptSeq` | 건물을 구분하는 기준 |
| `name` | `aptNm` | |
| `build_year` | `buildYear` | |
| `sgg_cd`, `umd_cd`, `umd_nm` | `sggCd`, `umdCd`, `umdNm` | |
| `jibun`, `land_cd`, `bonbun`, `bubun` | `jibun`, `landCd`, `bonbun`, `bubun` | |
| `road_nm`, `road_nm_bonbun`, `road_nm_bubun` | `roadNm`, `roadNmBonbun`, `roadNmBubun` | |
| `road_nm_sgg_cd`, `road_nm_cd`, `road_nm_seq`, `road_nmb_cd` | `roadNmSggCd`, `roadNmCd`, `roadNmSeq`, `roadNmbCd` | |
| `road_address` | (조합) | 도로명 + 건물 본번·부번을 화면 표시용으로 조합 |
| `is_land_leasehold` | `landLeaseholdGbn` | 토지임대부 아파트 여부 |
| `housing_type` | (없음) | 지금은 전부 `APT` |

### sale_transaction (매매 거래)

| 컬럼 | API 필드 | 비고 |
|---|---|---|
| `deal_date` | `dealYear`, `dealMonth`, `dealDay` | 날짜로 조합 |
| `deal_amount` | `dealAmount` | 쉼표 제거, 만원 단위 |
| `exclusive_area` | `excluUseAr` | |
| `floor` | `floor` | |
| `dong` | `aptDong` | |
| `deal_type` | `dealingGbn` | |
| `is_canceled`, `canceled_date` | `cdealType`, `cdealDay` | |
| `registered_date` | `rgstDate` | |
| `seller_type`, `buyer_type` | `slerGbn`, `buyerGbn` | |
| `agent_sgg_nm` | `estateAgentSggNm` | |
| `sgg_cd`, `deal_ym` | `sggCd`, 요청한 `DEAL_YMD` | 월별 전체 교체 범위 |
| `building_id`, `collected_at` | (없음) | 내부용 |
