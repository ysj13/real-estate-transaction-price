package com.realestate.transaction.dto;

import com.realestate.transaction.domain.RentTransaction;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 건물 상세 화면의 전세·월세 거래 한 줄. 금액은 만원, 면적은 ㎡.
 * monthlyRent 가 0 이면 전세다.
 * complexName 은 실거래에 적힌 단지명이다. 한 건물로 묶인 여러 단지의 거래를 구분하는 데 쓰고, 없으면 null.
 * contractType 은 받은 그대로의 계약 종류(신규, 갱신)이고, 적히지 않은 거래는 null.
 * usedRenewalRight 는 계약갱신요구권을 썼는지다.
 */
public record RentResponse(
        Long id,
        String complexName,
        LocalDate dealDate,
        BigDecimal exclusiveArea,
        Integer floor,
        Integer deposit,
        Integer monthlyRent,
        String contractType,
        boolean usedRenewalRight
) {
    public static RentResponse from(RentTransaction rent) {
        return new RentResponse(
                rent.getId(),
                rent.getComplexName(),
                rent.getDealDate(),
                rent.getExclusiveArea(),
                rent.getFloor(),
                rent.getDeposit(),
                rent.getMonthlyRent(),
                rent.getContractType(),
                rent.isUsedRenewalRight()
        );
    }
}
