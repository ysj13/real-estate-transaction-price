# 부동산 실거래가 조회 (real-estate-transaction-price)

국토교통부 실거래가 공개 데이터를 수집해 단지별 실거래가를 보여 주는 서비스입니다.

## 기술 스택

| 영역 | 기술 |
|---|---|
| 백엔드 | Java 25, Spring Boot 4, Spring Data JPA, Flyway |
| DB | PostgreSQL 18 |
| 프런트엔드 | React, TypeScript, Vite |

## 폴더 구조

```
backend/    Spring Boot 애플리케이션
frontend/   React 애플리케이션
docs/       API 검증 기록, 스키마 초안
```

## 데이터 출처

국토교통부, 한국부동산원 (공공데이터포털 아파트 매매 실거래가 상세 자료)
