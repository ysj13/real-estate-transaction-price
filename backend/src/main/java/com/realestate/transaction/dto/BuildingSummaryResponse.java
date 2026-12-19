package com.realestate.transaction.dto;

import com.realestate.transaction.domain.Building;
import com.realestate.transaction.repository.SaleTransactionRepository.LatestTradeRow;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 단지 목록의 한 줄.
 * latestDeal* 는 해제되지 않은 가장 최근 거래이고, 거래가 없으면 셋 다 null. 금액은 만원, 면적은 ㎡.
 */
public record BuildingSummaryResponse(
        Long id,
        String name,
        Integer buildYear,
        Integer latestDealAmount,
        LocalDate latestDealDate,
        BigDecimal latestDealExclusiveArea
) {

    /** latest 가 null 이면 거래 정보 없이 만든다. */
    public static BuildingSummaryResponse of(Building building, LatestTradeRow latest) {
        return new BuildingSummaryResponse(
                building.getId(),
                building.getName(),
                building.getBuildYear(),
                latest == null ? null : latest.getDealAmount(),
                latest == null ? null : latest.getDealDate(),
                latest == null ? null : latest.getExclusiveArea()
        );
    }
}
