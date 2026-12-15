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
import org.hibernate.annotations.CreationTimestamp;

/**
 * 매매 실거래 1건.
 * API 에 거래 고유 번호가 없어서 (sggCd, dealYm) 단위로 지우고 다시 넣는다.
 */
@Entity
@Table(name = "sale_transaction")
public class SaleTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 거래된 건물 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "building_id", nullable = false)
    private Building building;

    /** 법정동 시군구 코드 (sggCd) */
    @Column(nullable = false, length = 5)
    private String sggCd;

    /** 수집할 때 요청한 계약년월 (DEAL_YMD, YYYYMM) */
    @Column(nullable = false, length = 6)
    private String dealYm;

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
    private String agentSggNm;

    /** 수집 시각. 저장할 때 자동으로 채워진다. */
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant collectedAt;

    /** JPA 가 사용하는 기본 생성자 */
    protected SaleTransaction() {
    }

    public Long getId() {
        return id;
    }

    public Building getBuilding() {
        return building;
    }

    public String getSggCd() {
        return sggCd;
    }

    public String getDealYm() {
        return dealYm;
    }

    public LocalDate getDealDate() {
        return dealDate;
    }

    public Integer getDealAmount() {
        return dealAmount;
    }

    public BigDecimal getExclusiveArea() {
        return exclusiveArea;
    }

    public Integer getFloor() {
        return floor;
    }

    public String getDong() {
        return dong;
    }

    public String getDealType() {
        return dealType;
    }

    public boolean isCanceled() {
        return canceled;
    }

    public LocalDate getCanceledDate() {
        return canceledDate;
    }

    public LocalDate getRegisteredDate() {
        return registeredDate;
    }

    public String getSellerType() {
        return sellerType;
    }

    public String getBuyerType() {
        return buyerType;
    }

    public String getAgentSggNm() {
        return agentSggNm;
    }

    public Instant getCollectedAt() {
        return collectedAt;
    }
}
