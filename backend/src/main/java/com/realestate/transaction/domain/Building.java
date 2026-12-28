package com.realestate.transaction.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 건물. 건축물대장의 필지 + 주거 형태마다 한 줄이고, 같은 공동주택코드를 가진 필지는 한 건물이다.
 * 조회 API 가 읽는 칸만 적는다. 테이블에는 적재가 SQL 로 채우는 칸이 더 있다 (pnu, legal_dong_code, boundary, name, recap_title_name, title_name, road_address_name, trade_name).
 * 경계(boundary)는 값이 커서 필요할 때 저장소 쿼리로 따로 읽는다.
 * 컬럼 이름은 필드 이름을 snake_case 로 바꾼 것과 같다 (sigunguCode → sigungu_code).
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "building")
public class Building {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 주거 형태. HousingType 의 이름 (APT, ROW, OFFI) */
    @Column(nullable = false, length = 20)
    private String housingType;

    /** 보여 주는 이름. 대장·주소의 건물명이다 (display_name, DB 가 계산한다). 이름 출처(총괄표제부, 표제부, 도로명주소, 실거래 단지명) 가운데 서로 맞는 것이 없으면 비어 있다 */
    @Column(length = 200, insertable = false, updatable = false)
    private String displayName;

    /** 시군구 코드 5자리 */
    @Column(nullable = false, length = 5)
    private String sigunguCode;

    /** 법정동 이름 */
    @Column(nullable = false, length = 60)
    private String legalDongName;

    /** 대표 필지의 지번. 산이면 앞에 산이 붙는다 */
    @Column(length = 20)
    private String jibun;

    /** 도로명 주소. 시도부터 적힌 값 (예: 서울특별시 송파구 송파대로 345 (가락동)) */
    @Column(length = 300)
    private String roadAddress;

    /** 마커 위도 (WGS84). 좌표를 찾지 못한 건물은 비어 있다 */
    @Column(precision = 9, scale = 6)
    private BigDecimal latitude;

    /** 마커 경도 (WGS84). 좌표를 찾지 못한 건물은 비어 있다 */
    @Column(precision = 9, scale = 6)
    private BigDecimal longitude;

    /** 사용승인일 */
    private LocalDate approvedDate;

    /** 세대수 */
    private Integer householdCount;

    /** 동수 */
    private Integer dongCount;

    /** 최고 층수 (지상) */
    private Integer maxFloor;

    /** 주차대수 */
    private Integer parkingCount;

    /** 용적률, % */
    @Column(precision = 7, scale = 2)
    private BigDecimal floorAreaRatio;

    /** 건폐율, % */
    @Column(precision = 7, scale = 2)
    private BigDecimal buildingCoverageRatio;
}
