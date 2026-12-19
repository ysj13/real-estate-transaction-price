package com.realestate.transaction.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/**
 * 매매 실거래 1건.
 * API 에 거래 고유 번호가 없어서 (sigunguCode, dealYearMonth) 단위로 지우고 다시 넣는다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "sale_transaction")
public class SaleTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 거래된 건물. tradeSource 를 거쳐도 알 수 있지만, 건물별 거래 조회를 빠르게 하려고 중복해 둔다.
     * 저장할 때 tradeSource.building 과 같은 건물이어야 한다.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "building_id", nullable = false)
    private Building building;

    /** 거래가 신고된 실거래가 단지 (차수). 예: 압구정 현대6차 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trade_source_id", nullable = false)
    private TradeSource tradeSource;

    /** 거래 유형. APT, OFFI, ROW, DET. 주상복합은 한 건물에 아파트와 오피스텔 거래가 함께 있을 수 있다. */
    @Column(nullable = false, length = 20)
    private String housingType;

    /** 법정동 시군구 코드 (sggCd) */
    @Column(nullable = false, length = 5)
    private String sigunguCode;

    /** 수집할 때 요청한 계약년월 (DEAL_YMD, YYYYMM) */
    @Column(nullable = false, length = 6)
    private String dealYearMonth;

    /** 계약일 (dealYear, dealMonth, dealDay) */
    @Column(nullable = false)
    private LocalDate dealDate;

    /** 거래금액, 만원 단위 (dealAmount) */
    @Column(nullable = false)
    private Integer dealAmount;

    /** 전용면적, ㎡ (excluUseAr) */
    @Column(precision = 9, scale = 4)
    private BigDecimal exclusiveArea;

    /** 층 (floor) */
    private Integer floor;

    /** 아파트 동명 (aptDong) */
    @Column(length = 400)
    private String dong;

    /** 거래유형: 중개거래 / 직거래 (dealingGbn) */
    @Column(length = 20)
    private String dealType;

    /** 해제 여부 (cdealType) */
    @Column(name = "is_canceled", nullable = false)
    private boolean canceled;

    /** 해제사유 발생일 (cdealDay) */
    private LocalDate canceledDate;

    /** 등기일자 (rgstDate) */
    private LocalDate registeredDate;

    /** 매도자 구분: 개인/법인/공공기관/기타 (slerGbn) */
    @Column(length = 100)
    private String sellerType;

    /** 매수자 구분: 개인/법인/공공기관/기타 (buyerGbn) */
    @Column(length = 100)
    private String buyerType;

    /** 중개사 소재지, 시군구 단위 (estateAgentSggNm) */
    @Column(columnDefinition = "text")
    private String agentSigunguName;

    /** 수집 시각. 저장할 때 자동으로 채워진다. */
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant collectedAt;
}
