package com.realestate.transaction.dto;

import com.realestate.transaction.domain.Building;
import com.realestate.transaction.domain.BuildingMap;
import com.realestate.transaction.repository.SaleTransactionRepository.LatestTradeRow;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 지도 마커 하나. 좌표는 WGS84 위도·경도.
 * latestDeal* 는 해제되지 않은 가장 최근 거래이고, 거래가 없으면 셋 다 null. 금액은 만원, 면적은 ㎡.
 */
public record MapMarkerResponse(
        Long id,
        String name,
        String umdNm,
        BigDecimal latitude,
        BigDecimal longitude,
        Integer latestDealAmount,
        LocalDate latestDealDate,
        BigDecimal latestDealArea
) {

    /** latest 가 null 이면 거래 정보 없이 만든다. */
    public static MapMarkerResponse of(Building building, BuildingMap map, LatestTradeRow latest) {
        return new MapMarkerResponse(
                building.getId(),
                building.getName(),
                building.getUmdNm(),
                map.getLatitude(),
                map.getLongitude(),
                latest == null ? null : latest.getDealAmount(),
                latest == null ? null : latest.getDealDate(),
                latest == null ? null : latest.getArea()
        );
    }
}
