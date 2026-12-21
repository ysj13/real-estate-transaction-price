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
 * 건물을 찾는 열쇠는 따로 둔다: 실거래가 단지 코드는 {@link TradeSource}, 도로명주소·필지는 {@link BuildingAddress}.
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

    /** 대표 주택 유형. APT 아파트, OFFI 오피스텔, ROW 연립·다세대, DET 단독·다가구 */
    @Column(nullable = false, length = 20)
    private String housingType;

    /** 건물명. 건축물대장, 없으면 실거래가 단지명 */
    @Column(nullable = false, length = 100)
    private String name;

    /** 준공 연도. 건축물대장이 없어도 실거래가 buildYear 로 채운다. */
    private Integer buildYear;

    /** 법정동 시군구 코드 5자리 (sggCd) */
    @Column(nullable = false, length = 5)
    private String sigunguCode;

    /** 법정동 코드 10자리 중 뒤 5자리 (읍면동, umdCd). 앞 5자리는 sigunguCode */
    @Column(nullable = false, length = 5)
    private String legalDongCode;

    /** 법정동 이름 (umdNm) */
    @Column(nullable = false, length = 60)
    private String legalDongName;

    /** 대표 지번 (화면 표시용). 찾는 데는 BuildingAddress.pnu 를 쓴다. */
    @Column(length = 20)
    private String jibun;

    /** 대표 도로명 주소 (화면 표시용). 예: 통일로18길 34 */
    @Column(length = 100)
    private String roadAddress;

    /** 토지임대부 아파트 여부 (실거래가 landLeaseholdGbn) */
    @Column(name = "is_land_leasehold", nullable = false)
    private boolean landLeasehold;

    /** 사용승인일 (건축물대장 useAprDay) */
    private LocalDate approvedDate;

    /** 세대수 (건축물대장 hhldCnt, 없으면 K-apt) */
    private Integer householdCount;

    /** 동수 (건축물대장 mainBldCnt, 없으면 K-apt) */
    private Integer dongCount;

    /** 주차대수 (건축물대장 totPkngCnt, 없으면 K-apt) */
    private Integer parkingCount;

    /** 용적률, % (건축물대장 vlRat) */
    @Column(precision = 7, scale = 2)
    private BigDecimal floorAreaRatio;

    /** 건폐율, % (건축물대장 bcRat) */
    @Column(precision = 7, scale = 2)
    private BigDecimal buildingCoverageRatio;

    /** 주상복합 여부 */
    @Column(name = "is_mixed_use", nullable = false)
    private boolean mixedUse;

    /** 건축물대장 관리번호 (mgmBldrgstPk). 대장에 없는 건물은 null */
    @Column(length = 30, unique = true)
    private String registerPk;

    /** K-apt 단지코드 (kaptCode). 없으면 null */
    @Column(length = 20, unique = true)
    private String kaptCode;
}
