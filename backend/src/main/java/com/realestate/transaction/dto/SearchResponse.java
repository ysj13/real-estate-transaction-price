package com.realestate.transaction.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 검색 결과. 지역과 단지를 따로 돌려준다. 둘 다 이름이 검색어로 시작하는 것이 먼저 온다.
 *
 * @param regions   시군구와 법정동
 * @param buildings 단지. 좌표가 없는 단지는 지도에서 찾아갈 수 없어 뺀다
 */
public record SearchResponse(List<Region> regions, List<Building> buildings) {

    /**
     * @param unit       SIGUNGU 또는 DONG
     * @param code       시군구는 5자리, 법정동은 시군구 5자리 + 법정동 5자리
     * @param name       "강남구", "수원시 장안구", "역삼동"
     * @param parentName 시군구는 시도 이름("서울특별시"), 법정동은 시도와 시군구 이름("서울특별시 강남구"). 모르면 null
     * @param latitude   그 지역 단지 좌표의 평균 (WGS84)
     * @param longitude  그 지역 단지 좌표의 평균 (WGS84)
     */
    public record Region(RegionUnit unit, String code, String name, String parentName, BigDecimal latitude, BigDecimal longitude) {
    }

    /**
     * @param regionName 시도와 시군구 이름 (예: 서울특별시 서초구). 수집 대상에 없는 시군구면 null
     */
    public record Building(Long id, String name, String regionName, String legalDongName, BigDecimal latitude,
                           BigDecimal longitude, Integer householdCount) {
    }
}
