package com.realestate.transaction.dto;

import com.realestate.transaction.repository.SaleTransactionRepository.MonthlyPriceRow;

import java.math.BigDecimal;

/**
 * 한 달, 한 전용면적의 평균 거래가. 해제된 거래는 뺀다.
 *
 * @param yearMonth 계약 연월, YYYY-MM
 * @param exclusiveArea 전용면적 ㎡
 * @param avgAmount 평균 거래금액, 만원 (반올림)
 * @param dealCount 평균에 들어간 거래 수
 */
public record MonthlyPriceResponse(
        String yearMonth,
        BigDecimal exclusiveArea,
        long avgAmount,
        long dealCount
) {

    /** 저장소 집계 결과(dealYearMonth=YYYYMM, 평균은 실수)를 화면 형식으로 바꾼다. */
    public static MonthlyPriceResponse from(MonthlyPriceRow row) {
        String dealYearMonth = row.getDealYearMonth();
        String yearMonth = dealYearMonth.substring(0, 4) + "-" + dealYearMonth.substring(4, 6);
        return new MonthlyPriceResponse(yearMonth, row.getExclusiveArea(), Math.round(row.getAvgAmount()), row.getDealCount());
    }
}
