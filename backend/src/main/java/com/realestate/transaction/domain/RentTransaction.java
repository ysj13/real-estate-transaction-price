package com.realestate.transaction.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 전세·월세 실거래 1건. 건물의 거래 목록을 읽는 데만 쓰므로 화면에 나가는 칸만 적는다.
 * 넣는 일은 수집 쪽이 SQL 로 하고, 테이블에는 실거래 원본에서 온 칸이 더 있다
 * (closed_building_id, building_area_type_id, housing_type, sigungu_code, legal_dong_name, jibun, build_year,
 * contract_start_month, contract_end_month, previous_deposit, previous_monthly_rent).
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "rent_transaction")
public class RentTransaction {

    @Id
    private Long id;

    /** 거래된 건물 (building.id). 건물을 찾지 못했거나 헐린 건물에 붙은 거래는 비어 있다 */
    private Long buildingId;

    /** 단지명, 받은 그대로 (aptNm, offiNm, mhouseNm). 한 건물로 묶인 여러 단지의 거래를 구분한다 */
    @Column(length = 100)
    private String complexName;

    /** 계약일 (dealYear, dealMonth, dealDay) */
    @Column(nullable = false)
    private LocalDate dealDate;

    /** 보증금, 만원 단위 (deposit) */
    @Column(nullable = false)
    private Integer deposit;

    /** 월세, 만원 단위 (monthlyRent). 0 이면 전세다 */
    @Column(nullable = false)
    private Integer monthlyRent;

    /** 전용면적, ㎡ (excluUseAr) */
    @Column(precision = 12, scale = 4)
    private BigDecimal exclusiveArea;

    /** 층 (floor) */
    private Integer floor;

    /** 계약 종류, 받은 그대로: 신규, 갱신 (contractType). 적히지 않은 거래는 비어 있다 */
    @Column(length = 20)
    private String contractType;

    /** 계약갱신요구권을 썼는지 (useRRRight) */
    @Column(nullable = false)
    private boolean usedRenewalRight;
}
