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
 * 매매 실거래 1건. 단지의 거래 목록을 읽는 데만 쓰므로 화면에 나가는 칸만 적는다.
 * 넣는 일은 TradeApplyService 가 SQL 로 하고, 테이블에는 실거래 원본에서 온 칸이 더 있다
 * (trade_source_id, housing_type, sigungu_code, deal_year_month, dong, deal_type, canceled_date,
 * registered_date, seller_type, buyer_type, agent_sigungu_name, collected_at).
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "sale_transaction")
public class SaleTransaction {

    @Id
    private Long id;

    /** 거래된 건물 (building.id) */
    @Column(nullable = false)
    private Long buildingId;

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

    /** 해제 여부 (cdealType) */
    @Column(name = "is_canceled", nullable = false)
    private boolean canceled;
}
