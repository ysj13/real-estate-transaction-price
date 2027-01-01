package com.realestate.transaction.repository;

import com.realestate.transaction.domain.SaleTransaction;
import java.util.Optional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 매매 거래 조회. 지도에 적는 매매 가격도 여기서 낸다 (MapPriceRepository). */
public interface SaleTransactionRepository extends JpaRepository<SaleTransaction, Long>, MapPriceRepository {

    /** 한 건물의 거래를 최근 계약일 순으로 모두 조회한다. 같은 날이면 나중에 저장된 것부터. */
    List<SaleTransaction> findByBuildingIdOrderByDealDateDescIdDesc(Long buildingId);

    /** 한 건물의 해제되지 않은 거래 가운데 가장 최근 것. 같은 날이면 나중에 저장된 것. 없으면 비어 있다. */
    Optional<SaleTransaction> findFirstByBuildingIdAndCanceledFalseOrderByDealDateDescIdDesc(Long buildingId);

    /** 한 건물의 거래에 나온 전용면적을 중복 없이 작은 순으로 조회한다. 해제된 거래도 포함한다. */
    @Query("""
            select distinct s.exclusiveArea from SaleTransaction s
            where s.buildingId = :buildingId and s.exclusiveArea is not null
            order by s.exclusiveArea
            """)
    List<BigDecimal> findDistinctAreasByBuildingId(@Param("buildingId") Long buildingId);

    /** 매매의 전용면적별 거래 요약. 해제된 거래는 뺀다. 가격은 거래금액이다. */
    @Override
    @Query(nativeQuery = true, value = """
            with t as (
                select s.building_id, s.exclusive_area, s.deal_amount as amount, s.deal_date,
                       count(*) over w as deal_count, max(s.deal_date) over w as last_date
                from sale_transaction s
                join building b on b.id = s.building_id
                where b.housing_type in (:housingTypes)
                  and b.latitude between :southLatitude and :northLatitude
                  and b.longitude between :westLongitude and :eastLongitude
                  and not s.is_canceled and s.exclusive_area is not null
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

    /** 매매의 지역별 대표 평형대와 가격. 해제된 거래는 뺀다. 가격은 거래금액이다. */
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
                       cast(floor(t.exclusive_area) as int) as band, avg(s.deal_amount) as amount
                from sale_transaction s
                join building_area_type t on t.id = s.building_area_type_id
                join building b on b.id = t.building_id
                where b.housing_type in (:housingTypes) and b.latitude is not null
                  and not s.is_canceled and s.deal_date >= :since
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
}
