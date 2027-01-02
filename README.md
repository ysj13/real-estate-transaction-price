# 실거래뷰

수도권(서울·경기·인천) 아파트, 오피스텔, 연립·다세대의 매매·전세·월세 실거래가를 지도에서 보여 주는 서비스입니다.

**https://silgeoraeview.com**

## 기술 스택

| 영역 | 기술 |
|---|---|
| 백엔드 | Java 25, Spring Boot 4, Spring Data JPA, Flyway |
| DB | PostgreSQL 18 |
| 프론트엔드 | React 19, TypeScript, Vite, TanStack Query |
| 서버 | AWS Lightsail, Docker Compose, nginx, Cloudflare |
| 검사와 배포 | GitHub Actions, GitHub Container Registry |
| 모니터링 | Prometheus, Loki, Alloy, Grafana |

## ERD

건물과 거래를 잇는 주요 테이블입니다. 건물은 필지와 주거 형태마다 한 줄이고, 거래는 건물과 그 평형에 붙습니다. 건물의 시군구·법정동 코드는 법정동(`legal_dong`)의 코드와 같습니다. 헐린 건물(`closed_building`)의 거래는 그쪽에 붙고, 붙을 곳을 찾지 못하면 비워 둡니다.

```mermaid
erDiagram
    building ||--o{ building_parcel : "필지"
    building ||--o{ building_area_type : "평형"
    building |o--o{ sale_transaction : "매매"
    building |o--o{ rent_transaction : "전월세"
    building_area_type |o--o{ sale_transaction : "평형"
    building_area_type |o--o{ rent_transaction : "평형"
    closed_building ||--o{ closed_building_area_type : "평형"
    closed_building |o--o{ sale_transaction : "매매"
    closed_building |o--o{ rent_transaction : "전월세"
    legal_dong ||--o{ building : "법정동"

    building {
        bigint id PK
        varchar pnu "필지 번호"
        varchar housing_type "주거 형태"
        varchar display_name "보여 주는 이름"
        varchar sigungu_code "시군구 코드"
        varchar legal_dong_code "법정동 코드"
        varchar legal_dong_name "법정동"
        numeric latitude "위도"
        numeric longitude "경도"
        jsonb boundary "경계"
        date approved_date "사용승인일"
        int household_count "세대수"
    }
    building_parcel {
        varchar pnu PK "필지 번호"
        varchar housing_type PK "주거 형태"
        bigint building_id FK
    }
    building_area_type {
        bigint id PK
        bigint building_id FK
        numeric exclusive_area "전용면적"
        numeric supply_area "공급면적"
        int household_count "세대수"
    }
    sale_transaction {
        bigint id PK
        bigint building_id FK
        bigint building_area_type_id FK
        bigint closed_building_id FK
        date deal_date "계약일"
        int deal_amount "거래금액, 만원"
        numeric exclusive_area "전용면적"
        int floor "층"
        boolean is_canceled "해제 여부"
    }
    rent_transaction {
        bigint id PK
        bigint building_id FK
        bigint building_area_type_id FK
        bigint closed_building_id FK
        date deal_date "계약일"
        int deposit "보증금, 만원"
        int monthly_rent "월세, 만원. 0 이면 전세"
        numeric exclusive_area "전용면적"
        int floor "층"
    }
    closed_building {
        bigint id PK
        varchar pnu "필지 번호"
        varchar housing_type "주거 형태"
        date closed_date "말소일"
    }
    closed_building_area_type {
        bigint closed_building_id PK, FK
        numeric exclusive_area PK "전용면적"
    }
    legal_dong {
        varchar sigungu_code PK "시군구 코드"
        varchar legal_dong_code PK "법정동 코드"
        varchar sido_name "시도명"
        varchar sigungu_display_name "보여 주는 시군구 이름"
        varchar eup_myeon_dong_name "읍면동명"
        varchar ri_name "리명"
    }
```

## 아키텍처 구성도

![아키텍처 구성도: 사용자는 Cloudflare 를 거쳐 AWS Lightsail 서버의 nginx, Spring Boot, PostgreSQL 로 이어지고, 자료 수집은 개발 PC 에서, 배포는 GitHub Actions 로 한다](images/architecture.svg)
