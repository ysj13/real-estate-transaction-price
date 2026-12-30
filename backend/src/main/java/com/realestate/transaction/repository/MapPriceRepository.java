package com.realestate.transaction.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * 지도에 적는 가격을 내는 조회. 거래 유형마다 저장소가 하나씩 구현한다
 * (매매는 SaleTransactionRepository, 전세는 RentTransactionRepository). 고르는 일은 MapPriceRepositories 가 한다.
 * 두 구현은 읽는 테이블과 가격 칸, 빼는 거래(매매는 해제된 거래, 전세는 월세가 있는 거래)만 다르고 나머지 규칙은 같다.
 * 한쪽 규칙을 바꾸면 다른 쪽도 같이 바꾼다.
 */
public interface MapPriceRepository {

    /**
     * 전용면적별 거래 요약(by_area)의 줄마다 건축물대장의 평형(area_type)을 붙이는 조인. 매매·전세·월세가 같은 규칙으로 붙도록 한 곳에 둔다.
     * 전용면적이 1㎡ 미만으로 다른 평형 가운데 공급면적이 있고 세대수가 가장 많은 것이다. 세대수가 같으면 전용면적이 작은 쪽이고, 그런 평형이 없으면 빈다.
     * 화면의 패널이 평수를 내는 규칙(mapUtil.ts 의 pyOfTypes)과 같아야 마커와 패널의 평수가 같다. 한쪽을 바꾸면 다른 쪽도 같이 바꾼다.
     */
    String AREA_TYPE_JOIN = """
            left join lateral (
                select a.supply_area, a.household_count
                from building_area_type a
                where a.building_id = by_area.building_id and a.supply_area is not null
                  and a.exclusive_area > by_area.exclusive_area - 1 and a.exclusive_area < by_area.exclusive_area + 1
                order by a.household_count desc, a.exclusive_area
                limit 1
            ) area_type on true
            """;

    /**
     * 좌표가 사각형 범위 안에 있는 그 주거 형태 건물들의 전용면적별 거래 요약.
     * 건물을 고르는 조건은 BuildingRepository.findInBounds 와 같다. 건물 번호를 넘겨받지 않으므로 범위 안 건물이 많아도 된다.
     * dealCount 는 그 면적의 전체 거래 수, avgAmount 는 그 면적이 마지막으로 거래된 달의 평균 가격이다.
     * lastYearMonth 는 그 달(YYYYMM), lastDealCount 는 그 달의 거래 수다. 비슷한 면적끼리 합쳐 평균을 낼 때 쓴다.
     * 마지막 계약일이 든 달의 첫날부터의 거래가 곧 그 달의 거래다 (그보다 늦은 거래는 없다).
     * 거래를 한 번만 읽는다: 줄마다 그 면적의 거래 수와 마지막 계약일을 옆에 적어 두고(윈도 함수) 마지막 달의 줄만 골라 평균을 낸다.
     * 이유: 마지막 달의 거래를 찾으려고 거래 테이블에 다시 붙이면 테이블 전체를 훑는다.
     * supplyArea 와 householdCount 는 그 면적에 붙은 대장 평형의 공급면적과 세대수다 (AREA_TYPE_JOIN).
     */
    List<AreaPriceRow> findAreaPricesInBounds(Set<String> housingTypes, BigDecimal southLatitude, BigDecimal westLongitude,
                                              BigDecimal northLatitude, BigDecimal eastLongitude);

    /**
     * 지역마다 대표 평형대와 그 가격. 지역은 시군구 코드 + 법정동 코드의 앞 regionCodeLength 자리로 묶는다
     * (2 는 시도, 5 는 시군구, 10 은 법정동). 그 주거 형태의 좌표가 있는 건물만 센다.
     * 평형대(전용면적의 정수 부분, 예: 84)는 세대수와 가격 모두 건축물대장의 전용면적(building_area_type)으로 정한다.
     * 거래는 넣을 때 붙여 둔 평형을 따라간다.
     * <ul>
     *   <li>세대수는 대장의 평형별 세대수를 그대로 더한 값이라 거래가 한 번도 없는 평형도 센다.</li>
     *   <li>가격은 since 이후 거래를 건물별로 평균하고 그 값을 다시 평균한 것이다 (만원, 반올림).
     *       평형에 붙지 못한 거래는 뺀다.</li>
     *   <li>대표 평형대는 since 이후 거래가 있는 평형대 중 세대수가 가장 많은 것이다.
     *       세대수가 같으면 거래한 건물이 많은 쪽, 그다음은 작은 평형.</li>
     * </ul>
     * since 이후 거래가 없는 지역은 결과에 없다.
     */
    List<RegionPriceRow> findRegionPrices(Set<String> housingTypes, LocalDate since, int regionCodeLength);

    /** findAreaPricesInBounds 의 한 줄. supplyArea 와 householdCount 는 붙은 평형이 없으면 null. */
    interface AreaPriceRow {
        Long getBuildingId();

        BigDecimal getExclusiveArea();

        Long getDealCount();

        BigDecimal getAvgAmount();

        String getLastYearMonth();

        Long getLastDealCount();

        BigDecimal getSupplyArea();

        Integer getHouseholdCount();
    }

    /** findRegionPrices 의 한 줄. */
    interface RegionPriceRow {
        String getRegionCode();

        Integer getArea();

        Long getAverageAmount();
    }
}
