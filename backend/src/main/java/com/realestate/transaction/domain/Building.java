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
 * 건물. 화면에 보여 주는 단위로, 아파트는 단지 하나, 오피스텔·빌라·단독은 대개 건물 한 채다.
 * 조회 API 가 읽는 칸만 적는다. 테이블에는 수집이 SQL 로 채우는 칸이 더 있다 (housing_type, legal_dong_code, is_land_leasehold 와 값의 출처 칸들).
 * 건물을 찾는 열쇠는 trade_source(실거래가 단지 코드), building_address(필지 번호·도로명 키) 테이블에 따로 있고 수집·적재 코드가 SQL 로 쓴다.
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

    /** 건물명. 건축물대장, 없으면 실거래가 단지명 */
    @Column(nullable = false, length = 100)
    private String name;

    /** 준공 연도. 건축물대장이 없어도 실거래가 buildYear 로 채운다. */
    private Integer buildYear;

    /** 법정동 시군구 코드 5자리 (sggCd) */
    @Column(nullable = false, length = 5)
    private String sigunguCode;

    /** 법정동 이름 (umdNm) */
    @Column(nullable = false, length = 60)
    private String legalDongName;

    /** 대표 지번 (화면 표시용). 찾는 데는 building_address.pnu 를 쓴다. */
    @Column(length = 20)
    private String jibun;

    /** 대표 도로명 주소 (화면 표시용). 예: 통일로18길 34 */
    @Column(length = 100)
    private String roadAddress;

    /** 사용승인일. 이 값부터 건폐율까지 여섯 항목은 BuildingInfoResolver 만 고친다. */
    private LocalDate approvedDate;

    /** 세대수 */
    private Integer householdCount;

    /** 동수 */
    private Integer dongCount;

    /** 주차대수 */
    private Integer parkingCount;

    /** 용적률, % */
    @Column(precision = 7, scale = 2)
    private BigDecimal floorAreaRatio;

    /** 건폐율, % */
    @Column(precision = 7, scale = 2)
    private BigDecimal buildingCoverageRatio;
}
