package com.realestate.transaction.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 검색 결과. 지역과 건물을 따로 돌려준다. 이름으로 찾은 것은 검색어로 시작하는 것이 먼저 온다. 요청한 주거 형태의 건물만 대상이다.
 *
 * @param regions   시군구와 법정동. 그 주거 형태의 좌표가 있는 건물이 하나라도 있는 지역
 * @param buildings        건물. 이름이 맞는 건물, 이름이 맞는 지역 안의 건물, 이름이 맞는 첫 건물 가까이의 건물 순서로 이은 목록에서
 *                         요청한 만큼 건너뛴 다음 5개. 이름이 없는 건물은 나오지 않는다. 좌표가 없는 건물은 지도에서 찾아갈 수 없어 뺀다
 * @param hasMoreBuildings 이 뒤에 받을 건물이 더 있는가. 건너뛸 수 있는 상한에 닿으면 남아 있어도 false
 */
public record SearchResponse(List<Region> regions, List<Building> buildings, boolean hasMoreBuildings) {

    /**
     * @param unit       SIGUNGU 또는 DONG
     * @param code       시군구는 5자리, 법정동은 시군구 5자리 + 법정동 5자리
     * @param name       "강남구", "수원시 장안구", "역삼동"
     * @param parentName 시군구는 시도 이름("서울특별시"), 법정동은 시도와 시군구 이름("서울특별시 강남구"). 모르면 null
     * @param latitude   그 지역 건물 좌표의 평균 (WGS84)
     * @param longitude  그 지역 건물 좌표의 평균 (WGS84)
     */
    public record Region(RegionUnit unit, String code, String name, String parentName, BigDecimal latitude, BigDecimal longitude) {
    }

    /**
     * @param name       대장의 건물명. 없는 건물은 실거래 단지명
     * @param regionName 시도와 시군구 이름 (예: 서울특별시 서초구). 법정동(legal_dong)에 없는 시군구면 null
     * @param match      이 건물이 결과에 든 까닭
     */
    public record Building(Long id, String name, String regionName, String legalDongName, Match match) {
    }

    /** 건물이 검색 결과에 든 까닭. 목록은 이 순서로 잇고, 앞의 까닭으로 이미 든 건물은 뒤의 까닭으로 다시 넣지 않는다. */
    public enum Match {
        /** 이름에 검색어가 들어 있다 */
        NAME,
        /** 이름이 검색어와 맞는 지역(결과의 regions) 안에 있다 */
        REGION,
        /** 이름이 맞는 첫 건물 가까이에 있다 */
        NEARBY
    }
}
