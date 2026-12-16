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
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 실거래가 단지 코드. 실거래가 API 가 나눠 준 단지 하나가 한 행이다.
 * 건물 하나에 여러 개가 붙을 수 있다 (예: 압구정 현대6차, 7차 → 건물 하나).
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "trade_source",
        uniqueConstraints = @UniqueConstraint(columnNames = {"housing_type", "source_seq"}))
public class TradeSource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 이 단지 코드가 가리키는 건물 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "building_id", nullable = false)
    private Building building;

    /** 실거래가 API 종류. APT, OFFI, ROW, DET */
    @Column(nullable = false, length = 20)
    private String housingType;

    /** 실거래가 단지 일련번호 (aptSeq). housingType 과 함께 유일하다. */
    @Column(nullable = false, length = 30)
    private String sourceSeq;

    /** 실거래가 단지명 (aptNm). 예: 현대6차 */
    @Column(nullable = false, length = 100)
    private String sourceName;
}
