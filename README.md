# 부동산 실거래가 조회 (real-estate-transaction-price)

건축물대장으로 건물을 만들고, 국토교통부 실거래가 공개 데이터를 수집해 건물별 실거래가를 지도에 보여 주는 서비스입니다.
지금 거래는 수도권(서울·경기·인천)의 아파트, 오피스텔, 연립·다세대의 매매와 전세·월세를 수집합니다. 단독·다가구는 다루지 않습니다 (실거래의 지번이 가려져 와서 거래를 건물에 붙일 수 없습니다).

## 기술 스택

| 영역 | 기술 |
|---|---|
| 백엔드 | Java 25, Spring Boot 4, Spring Data JPA, Flyway |
| DB | PostgreSQL 18 |
| 프런트엔드 | React 19, TypeScript, Vite, 네이버 지도 |

## 폴더 구조

```
backend/    Spring Boot 애플리케이션 (조회 API, 수집·적재 기능)
frontend/   React 애플리케이션 (지도 화면 하나)
```

## 실행

1. `.env.example` 을 `.env` 로 복사해 인증키와 DB 비밀번호를 채웁니다.
2. `docker compose up -d` 로 PostgreSQL 을 띄웁니다.
3. `backend` 에서 `./gradlew bootRun` (18080). 스키마는 Flyway 가 만듭니다.
4. `frontend/.env.local` 에 `VITE_NAVER_MAP_CLIENT_ID`(네이버 클라우드 Maps 의 Client ID)와 `VITE_NAVER_MAP_STYLE_ID`(Map Style Editor 에서 발행한 스타일 ID, 없으면 기본 모양)를 적고 `npm install`, `npm run dev` (5173).

## 데이터 구조

건물 한 줄은 건축물대장의 필지 + 주거 형태입니다.

- 주거 형태는 아파트(`APT`), 연립·다세대(`ROW`), 오피스텔(`OFFI`) 세 가지입니다.
- 같은 공동주택코드를 가진 필지는 한 건물로 묶습니다.
- 헐린 건물은 `closed_building` 에 따로 둡니다 (폐쇄말소대장의 말소된 호가 있는 필지 + 주거 형태마다 한 줄). 헐리기 전의 거래가 붙을 곳이고 화면에는 나오지 않습니다.
- 거래는 지번으로 만든 필지 번호로 계약일에 서 있던 건물을 찾아 붙습니다. 계약일 전에 헐린 건물은 보지 않고, 헐고 다시 지은 필지에서는 새 건물의 사용승인일이 계약일보다 늦으면 헐린 건물입니다. 그 필지에 건물이 하나면 그 건물이고, 여럿이면 거래를 받은 API 의 주거 형태와 같은 건물입니다. 그런 건물도 없으면 거래의 전용면적과 1㎡ 안쪽으로 맞는 평형을 가진 건물이 하나뿐일 때 그 건물입니다. 찾지 못하면 건물을 비워 둡니다.
- 건물의 주거 형태는 건축물대장이, 거래의 주거 형태는 받은 API 가 정해서 둘이 다를 수 있습니다 (대장은 아파트인데 연립·다세대 API 로 거래가 오는 5층 건물 등).

| 테이블 | 내용 |
|---|---|
| `building` | 건물. 필지 + 주거 형태마다 한 줄 (건물명, 주소, 좌표, 경계, 세대수·동수·최고 층수·주차대수·사용승인일·용적률·건폐율) |
| `building_parcel` | 건물에 속한 필지. 거래의 필지 번호로 건물을 찾는 표 |
| `building_area_type` | 건물의 평형. 전용면적마다 공급면적과 세대수 |
| `closed_building`, `closed_building_area_type` | 헐린 건물과 그 평형의 전용면적. 거래를 붙이는 데 필요한 값(필지, 주거 형태, 말소일)만 있습니다 |
| `rent_transaction` | 전세·월세 거래 한 건. 월세가 0 이면 전세입니다. 건물·평형·헐린 건물에 붙는 방식은 매매와 같습니다 |
| `sale_transaction` | 매매 거래 한 건. 모든 주거 형태가 같이 씁니다. 붙은 건물(`building_id`)과 그 건물의 평형(`building_area_type_id`)을 가리킵니다. 헐린 건물에 붙은 거래는 `closed_building_id` 를 가리킵니다 |
| `register_recap_title`, `register_title`, `register_unit_area`, `register_attached_parcel` | 건축물대장 원본 (총괄표제부, 표제부, 전유부, 부속지번). 전유부에는 폐쇄말소대장의 말소된 호가 말소일(`closed_date`)과 함께 들어 있습니다 |
| `raw.api_response` | 실거래가 API 응답 원본 |
| `collection_target`, `collection_job` | 수집 대상 시군구, 시군구 + 계약월 단위의 수집 작업 |

## 화면이 쓰는 API

| API | 내용 |
|---|---|
| `GET /api/map/markers` | 화면 범위 안의 건물 마커와 전용면적별 거래 요약. `housingType` 의 건물만 (기본 `APT`) |
| `GET /api/map/region-summaries` | 넓은 배율에서 보여 주는 시도·시군구·법정동 요약. `housingType` 의 건물만 (기본 `APT`) |
| `GET /api/map/buildings/{id}/boundary` | 건물 경계 |
| `GET /api/buildings/{id}` | 건물 기본정보 (최고 층수 `maxFloor`, 세대수·동수·주차대수·사용승인일, 평형) |
| `GET /api/buildings/{id}/trades` | 건물의 매매 실거래 전부 (계약일 최신순). 거래마다 실거래에 적힌 단지명 `complexName` 이 있습니다 |
| `GET /api/buildings/{id}/rents` | 건물의 전세·월세 실거래 전부 (계약일 최신순). 월세 `monthlyRent` 가 0 이면 전세이고, 계약 종류 `contractType`(신규·갱신)과 갱신요구권 사용 여부 `usedRenewalRight` 가 있습니다 |
| `GET /api/search` | 건물·지역 이름 검색. `housingType` 의 건물만 (기본 `APT`) |

## 적재와 수집

`/api/admin/*` 관리용 API 로 수동 실행합니다 (인증이 없으므로 개발 PC 에서만 씁니다).
건물이 있어야 거래가 붙으므로 아래 순서로 돌립니다. `directory` 는 서버에서 본 폴더 경로입니다.

| 순서 | API | 하는 일 |
|---|---|---|
| 1 | `POST /api/admin/register/source/load?directory=` | 건축물대장 파일을 대장 원본 테이블에 넣습니다. 폴더에 `recap-title.zip`, `title.zip`, `exclusive-area.zip`, `attached-jibun.zip`, 그 아래 `closed` 폴더에 폐쇄말소대장의 `exclusive-area.zip` |
| 2 | `POST /api/admin/building/load?directory=` | 대장 원본으로 건물·필지·평형과 헐린 건물을 만듭니다. 폴더에 공동주택가격정보 `AL_D167_*.zip` |
| 3 | `POST /api/admin/building/shapes/load?directory=` | 건물의 좌표와 경계를 채웁니다. 폴더에 연속지적도형정보 `AL_D002_*.zip`. 모든 필지가 폴더에 있는 시도에 속한 건물만 비우고 다시 채우므로 시도 파일을 한 폴더에 모아 두고 돌립니다 |
| 4 | `POST /api/admin/collection/jobs?tradeKind=&housingType=&from=&to=`, `POST /api/admin/collection/run` | 한 거래 종류(`SALE` 매매, `RENT` 전월세), 한 주거 형태(`APT`, `OFFI`, `ROW`)의 계약월 범위(`yyyyMM`) 수집 작업을 만들고, 거래를 수집해 건물에 붙입니다 |
| 5 | `POST /api/admin/collection/reapply` | 받아 둔 실거래 원본을 API 를 부르지 않고 다시 반영합니다. 건물을 다시 적재하면 거래의 건물·평형 연결이 비므로 그 뒤에 돌립니다 |

모두 뒤에서 돌고, 진행은 각 경로의 `/status` 로 봅니다 (예: `GET /api/admin/register/source/status`).

## 데이터 출처

| 자료 | 출처 |
|---|---|
| 건물·평형 | 건축물대장 파일 (건축데이터 민간개방 시스템) |
| 필지 묶기 (공동주택코드) | 브이월드 공동주택가격정보 파일 |
| 좌표·경계 | 브이월드 연속지적도형정보 파일 |
| 아파트 매매 실거래가 | 국토교통부 실거래가 API (공공데이터포털 아파트 매매 실거래가 상세 자료) |
| 오피스텔 매매 실거래가 | 국토교통부 실거래가 API (공공데이터포털 오피스텔 매매 실거래가 자료) |
| 연립·다세대 매매 실거래가 | 국토교통부 실거래가 API (공공데이터포털 연립다세대 매매 실거래가 자료) |
| 아파트·오피스텔·연립다세대 전월세 실거래가 | 국토교통부 실거래가 API (공공데이터포털 아파트, 오피스텔, 연립다세대 전월세 실거래가 자료) |

K-apt 공동주택관리정보시스템과 브이월드 지오코딩 API 는 쓰지 않습니다.
