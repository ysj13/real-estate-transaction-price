# 부동산 실거래가 조회 (real-estate-transaction-price)

국토교통부 실거래가 공개 데이터를 수집해 아파트 단지별 실거래가를 지도에 보여 주는 서비스입니다.
지금은 수도권(서울·경기·인천)의 아파트 매매만 다룹니다.

## 기술 스택

| 영역 | 기술 |
|---|---|
| 백엔드 | Java 25, Spring Boot 4, Spring Data JPA, Flyway |
| DB | PostgreSQL 18 |
| 프런트엔드 | React 19, TypeScript, Vite, 카카오맵 |

## 폴더 구조

```
backend/    Spring Boot 애플리케이션 (조회 API, 수집·적재 기능)
frontend/   React 애플리케이션 (지도 화면 하나)
```

## 실행

1. `.env.example` 을 `.env` 로 복사해 인증키와 DB 비밀번호를 채웁니다.
2. `docker compose up -d` 로 PostgreSQL 을 띄웁니다.
3. `backend` 에서 `./gradlew bootRun` (8080). 스키마는 Flyway 가 만듭니다.
4. `frontend/.env.local` 에 `VITE_KAKAO_MAP_KEY`(카카오맵 JavaScript 키)를 적고 `npm install`, `npm run dev` (5173).

## 화면이 쓰는 API

| API | 내용 |
|---|---|
| `GET /api/map/markers` | 화면 범위 안의 단지 마커와 전용면적별 거래 요약 |
| `GET /api/map/region-summaries` | 넓은 배율에서 보여 주는 시도·시군구·법정동 요약 |
| `GET /api/map/buildings/{id}/boundary` | 단지 경계 |
| `GET /api/buildings/{id}` | 단지 기본정보 |
| `GET /api/buildings/{id}/trades` | 단지의 실거래 목록 |
| `GET /api/search` | 단지·지역 이름 검색 |

수집과 적재는 `/api/admin/*` 관리용 API 로 수동 실행합니다 (인증이 없으므로 개발 PC 에서만 씁니다).

## 데이터 출처

| 자료 | 출처 |
|---|---|
| 아파트 매매 실거래가 | 국토교통부 (공공데이터포털 아파트 매매 실거래가 상세 자료) |
| 세대수·동수·주차대수·사용승인일·평형 | 건축물대장 (건축데이터 민간개방 파일), K-apt 공동주택관리정보시스템 |
| 좌표·필지 경계 | 브이월드 (디지털 트윈국토) |
