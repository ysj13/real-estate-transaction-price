package com.realestate.transaction.dto;

import com.realestate.transaction.domain.SaleTransaction;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 단지 상세 화면의 거래 한 줄. 금액은 만원, 면적은 ㎡. */
public record TradeResponse(
        Long id,
        LocalDate dealDate,
        BigDecimal exclusiveArea,
        Integer floor,
        Integer dealAmount,
        boolean isCanceled
) {

    public static TradeResponse from(SaleTransaction trade) {
        return new TradeResponse(
                trade.getId(),
                trade.getDealDate(),
                trade.getExclusiveArea(),
                trade.getFloor(),
                trade.getDealAmount(),
                trade.isCanceled()
        );
    }
}
