package com.realestate.transaction.dto;

import java.math.BigDecimal;

/**
 * 지역 하나의 요약. 넓은 배율에서 건물 대신 지도에 찍는다. 요청한 주거 형태의 좌표가 있는 건물만 센다.
 *
 * @param unit 묶은 단위
 * @param name 시도는 "서울특별시", 시군구는 "강남구"·"수원시 장안구", 법정동은 "역삼동"
 * @param latitude 그 지역 건물 좌표의 평균 (WGS84)
 * @param longitude 그 지역 건물 좌표의 평균 (WGS84)
 * @param representativeArea 그 지역에서 세대수가 가장 많은 평형대의 전용면적 ㎡ (정수 부분, 예: 84). 최근 1년 거래가 있는 평형대 중에서 고른다.
 *                           대장에 세대수가 없는 지역은 거래한 건물이 가장 많은 평형대. 최근 1년 거래가 아예 없으면 null
 * @param averageAmount 대표 평형대의 최근 1년 거래가를 건물별로 평균하고 다시 평균한 값, 만원 (반올림). 거래가 없으면 null
 */
public record RegionSummaryResponse(
        RegionUnit unit,
        String name,
        BigDecimal latitude,
        BigDecimal longitude,
        Integer representativeArea,
        Long averageAmount
) {
}
