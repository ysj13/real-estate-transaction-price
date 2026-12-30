package com.realestate.transaction.dto;

import com.realestate.transaction.domain.Building;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 지도 마커 하나. 좌표는 WGS84 위도·경도.
 * 금액은 만원, 면적은 ㎡.
 * name 은 대장의 건물명이고 없으면 실거래 단지명, 둘 다 없으면 null (화면은 법정동 이름과 지번으로 대신한다).
 * 요청한 거래 유형이 매매나 전세면 areaPrices 에, 월세면 monthlyRents 에 전용면적별 거래 요약이 온다.
 * 요청하지 않은 쪽과 거래가 없는 건물은 빈 목록. householdCount 는 없으면 null.
 */
public record MapMarkerResponse(
        Long id,
        String name,
        String legalDongName,
        String jibun,
        Integer householdCount,
        BigDecimal latitude,
        BigDecimal longitude,
        List<AreaPrice> areaPrices,
        List<MonthlyRent> monthlyRents
) {

    /**
     * 전용면적 하나의 거래 요약.
     *
     * @param exclusiveArea 전용면적 ㎡
     * @param dealCount 전체 거래 수 (매매는 해제된 거래를 뺀다)
     * @param avgAmount 마지막으로 거래된 달의 평균 가격, 만원 (반올림). 매매는 거래금액, 전세는 보증금
     * @param lastYearMonth 마지막으로 거래된 달 (YYYYMM)
     * @param lastDealCount 그 달의 거래 수
     */
    public record AreaPrice(BigDecimal exclusiveArea, long dealCount, long avgAmount,
                            String lastYearMonth, long lastDealCount) {
    }

    /**
     * 전용면적 하나의 월세 요약. 가격은 평균이 아니라 가장 최근 계약 한 건의 것이다.
     *
     * @param exclusiveArea 전용면적 ㎡
     * @param dealCount 전체 월세 거래 수
     * @param deposit 가장 최근 계약의 보증금, 만원
     * @param monthlyRent 가장 최근 계약의 월세, 만원
     * @param dealDate 가장 최근 계약일
     */
    public record MonthlyRent(BigDecimal exclusiveArea, long dealCount, int deposit, int monthlyRent, LocalDate dealDate) {
    }

    /** areaPrices 나 monthlyRents 가 null 이면 빈 목록으로 만든다. */
    public static MapMarkerResponse of(Building building, List<AreaPrice> areaPrices, List<MonthlyRent> monthlyRents) {
        return new MapMarkerResponse(
                building.getId(),
                building.getDisplayName(),
                building.getLegalDongName(),
                building.getJibun(),
                building.getHouseholdCount(),
                building.getLatitude(),
                building.getLongitude(),
                areaPrices == null ? List.of() : areaPrices,
                monthlyRents == null ? List.of() : monthlyRents
        );
    }
}
