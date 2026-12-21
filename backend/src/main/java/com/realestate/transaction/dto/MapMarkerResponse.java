package com.realestate.transaction.dto;

import com.realestate.transaction.domain.Building;
import com.realestate.transaction.domain.BuildingMap;
import com.realestate.transaction.repository.SaleTransactionRepository.LatestTradeRow;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 지도 마커 하나. 좌표는 WGS84 위도·경도.
 * latestDeal* 는 해제되지 않은 가장 최근 거래이고, 거래가 없으면 셋 다 null. 금액은 만원, 면적은 ㎡.
 * areaPrices 는 전용면적별 거래 요약이고, 거래가 없으면 빈 목록. householdCount 는 없으면 null.
 */
public record MapMarkerResponse(
        Long id,
        String name,
        String legalDongName,
        String jibun,
        Integer householdCount,
        BigDecimal latitude,
        BigDecimal longitude,
        Integer latestDealAmount,
        LocalDate latestDealDate,
        BigDecimal latestDealExclusiveArea,
        List<AreaPrice> areaPrices
) {

    /**
     * 전용면적 하나의 거래 요약.
     *
     * @param exclusiveArea 전용면적 ㎡
     * @param dealCount 해제되지 않은 전체 거래 수
     * @param avgAmount 마지막으로 거래된 달의 평균 금액, 만원 (반올림)
     * @param lastYearMonth 마지막으로 거래된 달 (YYYYMM)
     * @param lastDealCount 그 달의 거래 수
     */
    public record AreaPrice(BigDecimal exclusiveArea, long dealCount, long avgAmount,
                            String lastYearMonth, long lastDealCount) {
    }

    /** latest 가 null 이면 거래 정보 없이 만든다. */
    public static MapMarkerResponse of(Building building, BuildingMap map, LatestTradeRow latest,
                                       List<AreaPrice> areaPrices) {
        return new MapMarkerResponse(
                building.getId(),
                building.getName(),
                building.getLegalDongName(),
                building.getJibun(),
                building.getHouseholdCount(),
                map.getLatitude(),
                map.getLongitude(),
                latest == null ? null : latest.getDealAmount(),
                latest == null ? null : latest.getDealDate(),
                latest == null ? null : latest.getExclusiveArea(),
                areaPrices == null ? List.of() : areaPrices
        );
    }
}
