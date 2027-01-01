package com.realestate.transaction.repository;

import com.realestate.transaction.domain.RentTransaction;
import java.util.Optional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 전세·월세 거래 조회. 지도에 적는 전세 가격(MapPriceRepository)과 월세 가격도 여기서 낸다. */
public interface RentTransactionRepository extends JpaRepository<RentTransaction, Long>, MapPriceRepository {

    /** 한 건물의 전세·월세 거래를 최근 계약일 순으로 모두 조회한다. 같은 날이면 나중에 저장된 것부터. */
    List<RentTransaction> findByBuildingIdOrderByDealDateDescIdDesc(Long buildingId);

    /** 한 건물의 전세·월세 거래 가운데 가장 최근 것. 같은 날이면 나중에 저장된 것. 없으면 비어 있다. */
    Optional<RentTransaction> findFirstByBuildingIdOrderByDealDateDescIdDesc(Long buildingId);

    /** 전세의 전용면적별 거래 요약. 월세가 있는 거래는 뺀다. 가격은 보증금이다. */
    @Override
    @Query(nativeQuery = true, value = """
            with t as (
                select s.building_id, s.exclusive_area, s.deposit as amount, s.deal_date,
                       count(*) over w as deal_count, max(s.deal_date) over w as last_date
                from rent_transaction s
                join building b on b.id = s.building_id
                where b.housing_type in (:housingTypes)
                  and b.latitude between :southLatitude and :northLatitude
                  and b.longitude between :westLongitude and :eastLongitude
                  and s.monthly_rent = 0 and s.exclusive_area is not null
                window w as (partition by s.building_id, s.exclusive_area)
            ),
            by_area as (
                select t.building_id, t.exclusive_area, t.deal_count, avg(t.amount) as avg_amount,
                       t.last_date, count(*) as last_deal_count
                from t
                where t.deal_date >= cast(date_trunc('month', t.last_date) as date)
                group by t.building_id, t.exclusive_area, t.deal_count, t.last_date
            )
            select by_area.building_id as "buildingId", by_area.exclusive_area as "exclusiveArea",
                   by_area.deal_count as "dealCount", by_area.avg_amount as "avgAmount",
                   to_char(by_area.last_date, 'YYYYMM') as "lastYearMonth", by_area.last_deal_count as "lastDealCount",
                   area_type.supply_area as "supplyArea", area_type.household_count as "householdCount"
            from by_area
            """ + AREA_TYPE_JOIN + """
            order by by_area.building_id, by_area.exclusive_area
            """)
    List<AreaPriceRow> findAreaPricesInBounds(
            @Param("housingTypes") Set<String> housingTypes,
            @Param("southLatitude") BigDecimal southLatitude,
            @Param("westLongitude") BigDecimal westLongitude,
            @Param("northLatitude") BigDecimal northLatitude,
            @Param("eastLongitude") BigDecimal eastLongitude);

    /** 전세의 지역별 대표 평형대와 가격. 월세가 있는 거래는 뺀다. 가격은 보증금이다. */
    @Override
    @Query(nativeQuery = true, value = """
            with households as (
                select left(b.sigungu_code || b.legal_dong_code, :regionCodeLength) as region_code,
                       cast(floor(t.exclusive_area) as int) as band, sum(t.household_count) as households
                from building_area_type t
                join building b on b.id = t.building_id
                where b.housing_type in (:housingTypes) and b.latitude is not null
                group by 1, 2
            ),
            building_price as (
                select left(b.sigungu_code || b.legal_dong_code, :regionCodeLength) as region_code,
                       cast(floor(t.exclusive_area) as int) as band, avg(s.deposit) as amount
                from rent_transaction s
                join building_area_type t on t.id = s.building_area_type_id
                join building b on b.id = t.building_id
                where b.housing_type in (:housingTypes) and b.latitude is not null
                  and s.monthly_rent = 0 and s.deal_date >= :since
                group by b.id, 1, 2
            ),
            price as (
                select region_code, band, count(*) as priced_count, avg(amount) as amount
                from building_price
                group by region_code, band
            )
            select distinct on (h.region_code)
                   h.region_code as "regionCode", h.band as "area", cast(round(p.amount) as bigint) as "averageAmount"
            from households h
            join price p on p.region_code = h.region_code and p.band = h.band
            order by h.region_code, h.households desc, p.priced_count desc, h.band
            """)
    List<RegionPriceRow> findRegionPrices(@Param("housingTypes") Set<String> housingTypes, @Param("since") LocalDate since,
                                          @Param("regionCodeLength") int regionCodeLength);

    /**
     * 좌표가 사각형 범위 안에 있는 그 주거 형태 건물들의 전용면적별 월세 요약. 전세(월세가 0 인 거래)는 뺀다.
     * 건물을 고르는 조건은 BuildingRepository.findInBounds 와 같다.
     * dealCount 는 그 면적의 전체 월세 거래 수이고, deposit·monthlyRent·dealDate 는 가장 최근 계약 한 건의 값이다.
     * 같은 날 계약이 여럿이면 나중에 저장된 것이다 (건물의 전월세 목록에서 맨 위에 오는 거래와 같다).
     * 이유: 월세는 보증금과 월세가 서로 맞물려 정해져서, 여러 건을 따로 평균하면 실제로 없던 조합이 나온다.
     * supplyArea 와 householdCount 는 매매·전세와 같다 (AREA_TYPE_JOIN).
     */
    @Query(nativeQuery = true, value = """
            with t as (
                select s.building_id, s.exclusive_area, s.deposit, s.monthly_rent, s.deal_date,
                       count(*) over (partition by s.building_id, s.exclusive_area) as deal_count,
                       row_number() over (partition by s.building_id, s.exclusive_area order by s.deal_date desc, s.id desc) as recency
                from rent_transaction s
                join building b on b.id = s.building_id
                where b.housing_type in (:housingTypes)
                  and b.latitude between :southLatitude and :northLatitude
                  and b.longitude between :westLongitude and :eastLongitude
                  and s.monthly_rent > 0 and s.exclusive_area is not null
            ),
            by_area as (
                select * from t where t.recency = 1
            )
            select by_area.building_id as "buildingId", by_area.exclusive_area as "exclusiveArea", by_area.deal_count as "dealCount",
                   by_area.deposit as "deposit", by_area.monthly_rent as "monthlyRent",
                   to_char(by_area.deal_date, 'YYYY-MM-DD') as "dealDate",
                   area_type.supply_area as "supplyArea", area_type.household_count as "householdCount"
            from by_area
            """ + AREA_TYPE_JOIN + """
            order by by_area.building_id, by_area.exclusive_area
            """)
    List<MonthlyRentRow> findMonthlyRentsInBounds(
            @Param("housingTypes") Set<String> housingTypes,
            @Param("southLatitude") BigDecimal southLatitude,
            @Param("westLongitude") BigDecimal westLongitude,
            @Param("northLatitude") BigDecimal northLatitude,
            @Param("eastLongitude") BigDecimal eastLongitude);

    /** findMonthlyRentsInBounds 의 한 줄. dealDate 는 YYYY-MM-DD. supplyArea 와 householdCount 는 붙은 평형이 없으면 null. */
    interface MonthlyRentRow {
        Long getBuildingId();

        BigDecimal getExclusiveArea();

        Long getDealCount();

        Integer getDeposit();

        Integer getMonthlyRent();

        String getDealDate();

        BigDecimal getSupplyArea();

        Integer getHouseholdCount();
    }
}
