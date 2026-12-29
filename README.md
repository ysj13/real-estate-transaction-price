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
deploy/     서버 구성의 설정 (nginx, Prometheus, Loki, 로그 수집기 Alloy, Grafana 대시보드)
```

## 실행

1. `.env.example` 을 `.env` 로 복사해 인증키와 DB 비밀번호를 채웁니다.
2. `docker compose up -d` 로 PostgreSQL 을 띄웁니다.
3. `backend` 에서 `./gradlew bootRun` (18080). 스키마는 Flyway 가 만듭니다.
4. `frontend/.env.local` 에 `VITE_NAVER_MAP_CLIENT_ID`(네이버 클라우드 Maps 의 Client ID)와 `VITE_NAVER_MAP_STYLE_ID`(Map Style Editor 에서 발행한 스타일 ID, 없으면 기본 모양)를 적고 `npm install`, `npm run dev` (5173).

### Docker 로 전부 띄우기

서버에 올릴 구성을 그대로 띄웁니다. 화면과 백엔드(`prod` 프로필), 모니터링이 뜹니다.

```
docker compose --profile app --profile monitoring up -d --build
```

| 주소 | 무엇 |
|---|---|
| `http://localhost:8088` | 화면과 조회 API. 밖에서 닿는 유일한 문(nginx)입니다 |
| `http://localhost:18080` | 백엔드. 관리 API 를 부를 때만 씁니다 |
| `http://localhost:3000` | Grafana (그래프, 로그 검색). 대시보드 "실거래뷰 백엔드" |
| `http://localhost:9090` | Prometheus (지표 저장소) |

- nginx 는 `GET /api/buildings`, `/api/map`, `/api/search` 와 화면 파일만 통과시킵니다. 관리 API(`/api/admin`)와 지표 주소는 404 로 답합니다. 주소(IP) 하나가 초당 10번(지역 요약은 1번)을 넘게 부르면 429 로 답합니다. 설정은 `deploy/nginx` 에 있습니다.
- 백엔드가 `./gradlew bootRun` 과 같은 포트(18080)를 쓰므로 둘 중 하나만 띄웁니다.
- DB 를 포함해 포트는 모두 이 컴퓨터 안(127.0.0.1)에서만 열립니다. Loki 와 백엔드의 지표 포트(18090, `/actuator/prometheus`)는 Docker 망 안에서만 닿습니다.
- 컨테이너 안의 백엔드는 `data/` 폴더를 `/data` 로 봅니다. 파일로 적재하는 관리 API 에는 `/data/...` 경로를 줍니다.
- 네이버 지도는 콘솔의 Web 서비스 URL 에 `http://localhost:8088` 을 더해야 나옵니다.
- Grafana 의 첫 계정은 `admin` 이고 비밀번호는 `.env` 의 `GRAFANA_ADMIN_PASSWORD`(없으면 `admin`)입니다.
- 로그는 이 구성으로 띄운 컨테이너의 것만 모읍니다. 지표는 15일, 로그는 14일 보관합니다.
- 내릴 때는 `docker compose --profile app --profile monitoring stop web backend prometheus loki alloy docker-socket-proxy grafana`.

서버에서는 `docker-compose.server.yml` 을 덮어써서 띄웁니다. 80·443 을 밖으로 열고 https 설정(`deploy/nginx/server.conf`)을 쓰며, 컴퓨터가 다시 켜지면 저절로 뜹니다. Cloudflare 를 거쳐 온 요청은 Cloudflare 서버 주소 범위(`deploy/nginx/cloudflare.conf`)에서 왔을 때만 `CF-Connecting-IP` 헤더의 주소를 사용자 주소로 읽어, 호출 제한과 접속 기록이 사용자별입니다. 인증서는 `deploy/nginx/certificates/` 에 `origin.pem`, `origin.key` 로 두고, `.env` 에 `SITE_DOMAIN` 과 `GRAFANA_ADMIN_PASSWORD` 가 없으면 뜨지 않습니다. 백엔드와 화면은 서버에서 만들지 않고 깃허브가 올린 이미지를 받아 씁니다.

```
sh deploy/update.sh
```

### 검색 엔진에 알리는 것

제목·설명·공유 미리보기는 `frontend/index.html`, 미리보기 그림은 `frontend/public/preview.png`(1200×630), 검색 로봇 규칙과 주소 목록은 `frontend/public/robots.txt`, `sitemap.xml` 에 있습니다. 모두 `https://silgeoraeview.com` 을 대표 주소로 적습니다. 건물 주소(`/buildings/번호`)는 제목과 설명이 첫 화면과 같아 주소 목록에 넣지 않습니다. 수집하는 지역이나 거래가 바뀌면 설명 문구와 그림도 고칩니다. 지도를 움직일 수 있는 범위(`frontend/src/serviceArea.ts`)도 수집하는 지역에 맞춥니다.

### 검사와 배포

- main 에 올리거나 PR 을 열면 깃허브(`.github/workflows/ci.yml`)가 백엔드 테스트와 화면 검사(prettier, 린트, 타입 검사와 빌드)를 돌립니다. 깃허브의 DB 에는 수집한 자료가 없어서, 자료가 있어야 도는 테스트는 건너뜁니다.
- main 에 올린 것이 검사를 통과하면 백엔드와 화면 이미지를 만들어 `ghcr.io/ysj13/real-estate-transaction-price/backend`, `/web` 에 올립니다. 화면에 넣을 운영용 지도 키는 저장소 비밀값 `NAVER_MAP_CLIENT_ID`, `NAVER_MAP_STYLE_ID` 에서 읽고, 없으면 이미지를 만들지 않습니다.
- 서버는 `deploy/update.sh` 를 cron 으로 몇 분마다 돌려 새 이미지를 가져갑니다. 설정 파일은 그 이미지를 만든 커밋의 것으로 맞추므로, 검사를 통과하지 못한 커밋은 서버에 반영되지 않습니다. 깃허브는 서버에 접속하지 않습니다.

## 데이터 구조

건물 한 줄은 건축물대장의 필지 + 주거 형태입니다.

- 주거 형태는 아파트(`APT`), 연립·다세대(`ROW`), 오피스텔(`OFFI`) 세 가지입니다.
- 같은 공동주택코드를 가진 필지는 한 건물로 묶습니다.
- 헐린 건물은 `closed_building` 에 따로 둡니다 (폐쇄말소대장의 말소된 호가 있는 필지 + 주거 형태마다 한 줄). 헐리기 전의 거래가 붙을 곳이고 화면에는 나오지 않습니다.
- 거래는 지번으로 만든 필지 번호로 계약일에 서 있던 건물을 찾아 붙습니다. 계약일 전에 헐린 건물은 보지 않고, 헐고 다시 지은 필지에서는 새 건물의 사용승인일이 계약일보다 늦으면 헐린 건물입니다. 그 필지에 건물이 하나면 그 건물이고, 여럿이면 거래를 받은 API 의 주거 형태와 같은 건물입니다. 그런 건물도 없으면 거래의 전용면적과 1㎡ 안쪽으로 맞는 평형을 가진 건물이 하나뿐일 때 그 건물입니다. 찾지 못하면 건물을 비워 둡니다.
- 건물의 주거 형태는 건축물대장이, 거래의 주거 형태는 받은 API 가 정해서 둘이 다를 수 있습니다 (대장은 아파트인데 연립·다세대 API 로 거래가 오는 5층 건물 등).

| 테이블 | 내용 |
|---|---|
| `building` | 건물. 필지 + 주거 형태마다 한 줄 (건물명, 주소, 좌표, 경계, 세대수·동수·최고 층수·주차대수·사용승인일·용적률·건폐율). 이름은 출처별로 따로 둡니다: 총괄표제부 `recap_title_name`, 표제부 `title_name`, 도로명주소 `road_address_name`, 붙은 거래에 가장 많이 나온 실거래 단지명 `trade_name` (거래를 반영할 때 고칩니다. 단지명 자리에 지번이 적힌 거래는 세지 않습니다). `name` 은 앞의 셋에서 고른 대장·주소의 건물명입니다. 보여 주는 이름 `display_name` 은 네 출처 가운데 빈칸을 빼고 한 이름이 다른 이름에 들어 있는 쌍이 하나라도 있으면 `name` 이고, 없으면 비어 있습니다 |
| `building_parcel` | 건물에 속한 필지. 거래의 필지 번호로 건물을 찾는 표 |
| `building_area_type` | 건물의 평형. 전용면적마다 공급면적과 세대수 |
| `closed_building`, `closed_building_area_type` | 헐린 건물과 그 평형의 전용면적. 거래를 붙이는 데 필요한 값(필지, 주거 형태, 말소일)만 있습니다 |
| `rent_transaction` | 전세·월세 거래 한 건. 월세가 0 이면 전세입니다. 건물·평형·헐린 건물에 붙는 방식은 매매와 같습니다 |
| `subway_station` | 지하철역. 역 하나의 노선 하나가 한 줄입니다. 받은 그대로 담고, 건물과의 거리는 조회할 때 좌표로 계산합니다. |
| `sale_transaction` | 매매 거래 한 건. 모든 주거 형태가 같이 씁니다. 붙은 건물(`building_id`)과 그 건물의 평형(`building_area_type_id`)을 가리킵니다. 헐린 건물에 붙은 거래는 `closed_building_id` 를 가리킵니다 |
| `register_recap_title`, `register_title`, `register_unit_area`, `register_attached_parcel` | 건축물대장 원본 (총괄표제부, 표제부, 전유부, 부속지번). 전유부에는 폐쇄말소대장의 말소된 호가 말소일(`closed_date`)과 함께 들어 있습니다 |
| `road_address_building` | 도로명주소 건물DB 원본. 건물(동)마다 한 줄이고 시군구가 적은 단지 이름(시군구용 건물명)이 들어 있습니다. 건물 이름을 정할 때 읽습니다. |
| `raw.api_response` | 실거래가 API 응답 원본 |
| `collection_target`, `collection_job` | 수집 대상 시군구, 시군구 + 계약월 단위의 수집 작업 |

## 화면이 쓰는 API

| API | 내용 |
|---|---|
| `GET /api/map/markers` | 화면 범위 안의 건물 마커와 전용면적별 거래 요약. `housingTypes` 의 건물만 (쉼표로 여러 개, 기본 `APT`). 가격은 `dealKind` 의 거래로 냅니다 (`SALE` 매매, `JEONSE` 전세, 기본 `SALE`). 좌표가 위도·경도의 범위를 벗어나거나 화면 범위가 0.3도보다 넓으면 400 |
| `GET /api/map/region-summaries` | 넓은 배율에서 보여 주는 시도·시군구·법정동 요약. `housingTypes` 의 건물만 (쉼표로 여러 개, 기본 `APT`). 가격은 `dealKind` 의 거래로 냅니다. 계산이 무거워 결과를 10분 동안 메모리에 담아 두므로, 가격은 자료가 바뀌고 늦어도 10분 뒤에, 지역 목록과 좌표는 늦어도 20분 뒤에 반영됩니다 (지역별 건물 집계도 따로 10분 담아 두고 같이 쓰기 때문입니다) |
| `GET /api/map/buildings/{id}/boundary` | 건물 경계 |
| `GET /api/buildings/{id}` | 건물 기본정보 (최고 층수 `maxFloor`, 세대수·동수·주차대수·사용승인일, 평형) |
| `GET /api/buildings/{id}/sales` | 건물의 매매 실거래 전부 (계약일 최신순). 거래마다 실거래에 적힌 단지명 `complexName` 이 있습니다 |
| `GET /api/buildings/{id}/rents` | 건물의 전세·월세 실거래 전부 (계약일 최신순). 월세 `monthlyRent` 가 0 이면 전세이고, 계약 종류 `contractType`(신규·갱신)과 갱신요구권 사용 여부 `usedRenewalRight` 가 있습니다 |
| `GET /api/buildings/{id}/nearby` | 건물 주변 정보. 지금은 직선거리 1km 안의 지하철역(`subwayStations`: 역 이름, 노선명, 직선거리 미터)을 가까운 순으로 줍니다. 환승역은 노선마다 한 줄입니다. 걷는 길의 거리가 아닙니다. |
| `GET /api/search` | 건물·지역 이름 검색. `housingTypes` 의 건물만 (쉼표로 여러 개, 기본 `APT`). 지역은 5개까지 돌려줍니다. 건물은 결과에 든 까닭(`match`)의 순서로 이은 목록에서 `buildingOffset`(기본 0, 0~25) 개를 건너뛴 다음 5개가 오고, 더 받을 것이 있으면 `hasMoreBuildings` 가 true 입니다 (한 검색어에서 30개까지). 앞에서 든 건물은 다시 넣지 않습니다: 이름에 검색어가 든 건물(`NAME`, 검색어가 두 글자 이상일 때만), 찾은 지역 안의 건물(`REGION`, 세대수가 많은 순), 이름이 맞는 첫 건물에서 위아래·좌우 0.02도 안의 건물(`NEARBY`, 가까운 순). 이름으로 찾은 것은 검색어로 시작하는 것이 먼저 오고, 지도 중심(`centerLat`, `centerLng`, 둘 다 주거나 둘 다 생략)을 주면 그 안에서 가까운 것이 먼저, 안 주면 큰 것(건물은 세대수, 지역은 건물 수)이 먼저 옵니다. 지역은 시군구가 법정동보다 먼저입니다. 지역 목록은 10분 동안 메모리에 담아 둔 집계에서 찾습니다. 검색어가 50자를 넘거나 쓸 수 없는 글자(코드 0)가 있거나, 중심 좌표나 `buildingOffset` 이 올바르지 않으면 400 |

건물 이름(`name`)은 마커·기본정보·검색 모두 대장·주소의 건물명입니다. 이름 출처(총괄표제부, 표제부, 도로명주소, 실거래 단지명)끼리 맞는 이름이 없는 건물은 이름이 비어 있고 화면은 법정동과 지번으로 적습니다. 이유: 출처마다 오타와 다른 이름이 섞여 있어 한 출처만으로는 틀린 이름을 보여 줄 수 있습니다.

## 적재와 수집

`/api/admin/*` 관리용 API 로 수동 실행합니다 (인증이 없으므로 개발 PC 에서만 씁니다).
건물이 있어야 거래가 붙으므로 아래 순서로 돌립니다. `directory` 는 서버에서 본 폴더 경로입니다.

| 순서 | API | 하는 일 |
|---|---|---|
| 1 | `POST /api/admin/register/source/load?directory=` | 건축물대장 파일을 대장 원본 테이블에 넣습니다. 폴더에 `recap-title.zip`, `title.zip`, `exclusive-area.zip`, `attached-jibun.zip`, 그 아래 `closed` 폴더에 폐쇄말소대장의 `exclusive-area.zip` |
| 2 | `POST /api/admin/building/load?directory=` | 대장 원본으로 건물·필지·평형과 헐린 건물을 만듭니다. 폴더에 공동주택가격정보 `AL_D167_*.zip`. 건물 이름은 총괄표제부, 표제부, 도로명주소 건물명 순으로 있는 것을 쓰고, 표제부 이름이 도로명주소 건물명으로 시작하고 더 길면(뒤에 동 이름이 붙은 것) 도로명주소 건물명을 씁니다 |
| 3 | `POST /api/admin/building/shapes/load?directory=` | 건물의 좌표와 경계를 채웁니다. 폴더에 연속지적도형정보 `AL_D002_*.zip`. 모든 필지가 폴더에 있는 시도에 속한 건물만 비우고 다시 채우므로 시도 파일을 한 폴더에 모아 두고 돌립니다 |
| 4 | `POST /api/admin/collection/jobs?tradeKind=&housingType=&from=&to=`, `POST /api/admin/collection/run` | 한 거래 종류(`SALE` 매매, `RENT` 전월세), 한 주거 형태(`APT`, `OFFI`, `ROW`)의 계약월 범위(`yyyyMM`) 수집 작업을 만들고, 거래를 수집해 건물에 붙입니다 |
| 5 | `POST /api/admin/collection/reapply` | 받아 둔 실거래 원본을 API 를 부르지 않고 다시 반영합니다. 건물을 다시 적재하면 거래의 건물·평형 연결이 비므로 그 뒤에 돌립니다 |
| 6 | `POST /api/admin/nearby/subway-stations/load?file=` | 지하철역 파일(xlsx)을 넣습니다. 있던 줄을 모두 지우고 다시 넣으며, 바로 끝나고 넣은 줄 수와 그중 좌표 없이 넣은 줄 수를 돌려줍니다. 다른 단계와 순서가 없습니다. |
| 7 | `POST /api/admin/road-address/buildings/load?file=` | 도로명주소 건물DB 전체분(zip)을 넣습니다. 수집 대상 시군구의 줄만 넣고 있던 줄은 지우고 다시 넣으며, 30초쯤 걸리고 읽은 파일 수와 넣은 줄 수를 돌려줍니다. 건물 이름에 반영하려면 그 뒤에 2번을 돌립니다. |

1~5 는 뒤에서 돌고, 진행은 각 경로의 `/status` 로 봅니다 (예: `GET /api/admin/register/source/status`).

## 데이터 출처와 받는 곳

데이터마다 만드는 기관이 달라 받는 곳도 다릅니다. 파일은 직접 내려받아 `data/` 아래에 넣고 (깃에는 올리지 않습니다), 실거래가는 API 로 수집합니다.

### 파일로 받는 것

| 자료 | 쓰는 곳 | 받는 곳 | 고를 것 | 넣는 곳과 이름 |
|---|---|---|---|---|
| 건축물대장 | 건물·필지·평형 | [건축HUB 대용량 제공 서비스](https://www.hub.go.kr/portal/opn/lps/idx-lgcpt-pvsn-srvc-list.do) (로그인 필요) | 구분 "건축물대장"의 총괄표제부, 표제부, 전유공용면적, 부속지번. 전국 파일 하나씩 | `data/building-register/연-월/` 에 `recap-title.zip`, `title.zip`, `exclusive-area.zip`, `attached-jibun.zip` 으로 이름을 바꿔 넣습니다 |
| 폐쇄말소대장 | 헐린 건물 | 위와 같은 곳 | 구분 "폐쇄말소대장"의 전유공용면적 | 위 폴더 아래 `closed/exclusive-area.zip` |
| 공동주택가격정보 | 같은 단지의 필지를 한 건물로 묶기 (공동주택코드) | [브이월드 공간정보 다운로드](https://www.vworld.kr/dtmk/dtmk_ntads_s001.do) (로그인 필요) | 공동주택가격정보, 시도별 (서울 11, 인천 28, 경기 41) | `data/vworld/AL_D167_시도_날짜.zip`, 받은 이름 그대로 |
| 연속지적도형정보 | 건물의 좌표와 경계 | 위와 같은 곳 | 연속지적도형정보, 시도별, 구분 전체데이터, 형식 SHP | `data/vworld/AL_D002_시도_날짜.zip`, 받은 이름 그대로 |
| 전국도시철도역사정보표준데이터 | 건물 가까이의 지하철역 | [철도 데이터 포털](https://data.kric.go.kr/rips/M_01_01/detail.do?id=32) (로그인 없음. [공공데이터포털 안내](https://www.data.go.kr/data/15013205/standard.do)) | "다운로드" 단추 하나 (xlsx, 전국 1,099줄) | `data/subway-station/stations.xlsx` |
| 건물DB | 건물 이름 (단지 전체의 이름) | [주소기반산업지원서비스 주소정보 다운로드](https://business.juso.go.kr/jst/jstAddressDetailsSearch) (로그인 없음) | 공개하는 주소(속성)의 건물DB, 월별 전체분 | `data/juso/` 아래 zip 그대로 |

- 건축HUB 는 전월분을 다음 달 20일쯤 올립니다. 새로 받으면 "적재와 수집"의 1 → 2 → 3 → 5 순서로 다시 돌립니다.
- 브이월드는 500MB 이상인 파일(연속지적도 경기, 약 783MB)을 "선택다운로드"로만 주고, 전용 다운로더가 깔려 있어야 받아집니다.

### API 로 받는 것

국토교통부 실거래가 자료이고, [공공데이터포털](https://www.data.go.kr)에서 자료마다 활용신청을 해서 받은 인증키를 `.env` 의 `MOLIT_SERVICE_KEY` 에 적습니다. 전체 파일은 제공되지 않습니다.

| 자료 (공공데이터포털에서 찾는 이름) | 주소 (`https://apis.data.go.kr/1613000/` 뒤) |
|---|---|
| 아파트 매매 실거래가 상세 자료 | `RTMSDataSvcAptTradeDev/getRTMSDataSvcAptTradeDev` |
| 오피스텔 매매 실거래가 자료 | `RTMSDataSvcOffiTrade/getRTMSDataSvcOffiTrade` |
| 연립다세대 매매 실거래가 자료 | `RTMSDataSvcRHTrade2/getRTMSDataSvcRHTrade2` |
| 아파트 전월세 실거래가 자료 | `RTMSDataSvcAptRent/getRTMSDataSvcAptRent` |
| 오피스텔 전월세 실거래가 자료 | `RTMSDataSvcOffiRent/getRTMSDataSvcOffiRent` |
| 연립다세대 전월세 실거래가 자료 | `RTMSDataSvcRHRent/getRTMSDataSvcRHRent` |

K-apt 공동주택관리정보시스템과 브이월드 지오코딩 API 는 쓰지 않습니다.
