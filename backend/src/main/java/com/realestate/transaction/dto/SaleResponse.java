package com.realestate.transaction.dto;

import com.realestate.transaction.domain.SaleTransaction;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 건물 상세 화면의 거래 한 줄. 금액은 만원, 면적은 ㎡.
 * complexName 은 실거래에 적힌 단지명이다. 한 건물로 묶인 여러 단지의 거래를 구분하는 데 쓰고, 없으면 null.
 */
public record TradeResponse(
        Long id,
        String complexName,
        LocalDate dealDate,
        BigDecimal exclusiveArea,
        Integer floor,
        Integer dealAmount,
        boolean isCanceled
) {

    public static TradeResponse from(SaleTransaction trade) {
        return new TradeResponse(
                trade.getId(),
                trade.getComplexName(),
                trade.getDealDate(),
                trade.getExclusiveArea(),
                trade.getFloor(),
                trade.getDealAmount(),
                trade.isCanceled()
        );
    }
}
