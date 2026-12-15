package com.realestate.transaction.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 건물(단지). 아파트는 단지 전체가 한 행이다.
 * 컬럼 이름은 필드 이름을 snake_case 로 바꾼 것과 같다 (sggCd → sgg_cd).
 */
@Entity
@Table(name = "building")
public class Building {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 주택 유형. 지금은 전부 APT */
    @Column(nullable = false, length = 20)
    private String housingType;

    /** 실거래가 API의 단지 일련번호 (aptSeq). housingType 과 함께 유일하다. */
    @Column(nullable = false, length = 30)
    private String sourceSeq;

    /** 단지명 (aptNm) */
    @Column(nullable = false, length = 100)
    private String name;

    /** 건축년도 (buildYear) */
    private Integer buildYear;

    /** 법정동 시군구 코드 (sggCd) */
    @Column(nullable = false, length = 5)
    private String sggCd;

    /** 법정동 읍면동 코드 (umdCd) */
    @Column(nullable = false, length = 5)
    private String umdCd;

    /** 법정동 이름 (umdNm) */
    @Column(nullable = false, length = 60)
    private String umdNm;

    /** 지번 (jibun) */
    @Column(length = 20)
    private String jibun;

    /** 법정동 지번 코드 (landCd) */
    @Column(length = 1)
    private String landCd;

    /** 법정동 본번 (bonbun) */
    @Column(length = 4)
    private String bonbun;

    /** 법정동 부번 (bubun) */
    @Column(length = 4)
    private String bubun;

    /** 도로명 (roadNm) */
    @Column(length = 100)
    private String roadNm;

    /** 도로명 시군구 코드 (roadNmSggCd) */
    @Column(length = 5)
    private String roadNmSggCd;

    /** 도로명 코드 (roadNmCd) */
    @Column(length = 7)
    private String roadNmCd;

    /** 도로명 일련번호 코드 (roadNmSeq) */
    @Column(length = 2)
    private String roadNmSeq;

    /** 도로명 지상지하 코드 (roadNmbCd) */
    @Column(length = 1)
    private String roadNmbCd;

    /** 도로명 건물 본번 (roadNmBonbun) */
    @Column(length = 5)
    private String roadNmBonbun;

    /** 도로명 건물 부번 (roadNmBubun) */
    @Column(length = 5)
    private String roadNmBubun;

    /** 화면 표시용으로 조합한 도로명 주소. 예: 통일로18길 34 */
    @Column(length = 100)
    private String roadAddress;

    /** 토지임대부 아파트 여부 (landLeaseholdGbn) */
    @Column(name = "is_land_leasehold", nullable = false)
    private boolean landLeasehold;

    /** JPA 가 사용하는 기본 생성자 */
    protected Building() {
    }

    public Long getId() {
        return id;
    }

    public String getHousingType() {
        return housingType;
    }

    public String getSourceSeq() {
        return sourceSeq;
    }

    public String getName() {
        return name;
    }

    public Integer getBuildYear() {
        return buildYear;
    }

    public String getSggCd() {
        return sggCd;
    }

    public String getUmdCd() {
        return umdCd;
    }

    public String getUmdNm() {
        return umdNm;
    }

    public String getJibun() {
        return jibun;
    }

    public String getLandCd() {
        return landCd;
    }

    public String getBonbun() {
        return bonbun;
    }

    public String getBubun() {
        return bubun;
    }

    public String getRoadNm() {
        return roadNm;
    }

    public String getRoadNmSggCd() {
        return roadNmSggCd;
    }

    public String getRoadNmCd() {
        return roadNmCd;
    }

    public String getRoadNmSeq() {
        return roadNmSeq;
    }

    public String getRoadNmbCd() {
        return roadNmbCd;
    }

    public String getRoadNmBonbun() {
        return roadNmBonbun;
    }

    public String getRoadNmBubun() {
        return roadNmBubun;
    }

    public String getRoadAddress() {
        return roadAddress;
    }

    public boolean isLandLeasehold() {
        return landLeasehold;
    }
}
