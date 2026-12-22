package com.realestate.transaction.repository;

import com.realestate.transaction.domain.SaleTransaction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SaleTransactionRepository extends JpaRepository<SaleTransaction, Long> {

    /** 한 건물의 거래를 최근 계약일 순으로 조회한다. 같은 날이면 나중에 저장된 것부터. 건수는 Pageable 로 제한한다. */
    List<SaleTransaction> findByBuildingIdOrderByDealDateDescIdDesc(Long buildingId, Pageable pageable);

    /** 월별 전체 교체를 위해 한 시군구의 한 계약월 거래를 모두 지운다. 지운 건수를 돌려준다. */
    long deleteBySigunguCodeAndDealYearMonth(String sigunguCode, String dealYearMonth);

    /** 한 건물의 거래에 나온 전용면적을 중복 없이 작은 순으로 조회한다. 해제된 거래도 포함한다. */
    @Query("""
            select distinct s.exclusiveArea from SaleTransaction s
            where s.building.id = :buildingId and s.exclusiveArea is not null
            order by s.exclusiveArea
            """)
    List<BigDecimal> findDistinctAreasByBuildingId(@Param("buildingId") Long buildingId);

    /** 주어진 건물들의 가장 최근 거래 1건씩. 해제된 거래는 뺀다. 같은 날이면 나중에 저장된 것. 목록이 비어 있으면 부르지 않는다. */
    @Query(nativeQuery = true, value = """
            select distinct on (s.building_id)
                   s.building_id as "buildingId", s.deal_amount as "dealAmount",
                   s.deal_date as "dealDate", s.exclusive_area as "exclusiveArea"
            from sale_transaction s
            where s.building_id in (:buildingIds) and not s.is_canceled
            order by s.building_id, s.deal_date desc, s.id desc
            """)
    List<LatestTradeRow> findLatestTradesByBuildingIds(@Param("buildingIds") List<Long> buildingIds);

    /**
     * 주어진 건물들의 전용면적별 거래 요약. 해제된 거래는 뺀다. 목록이 비어 있으면 부르지 않는다.
     * dealCount 는 그 면적의 전체 거래 수, avgAmount 는 그 면적이 마지막으로 거래된 달의 평균 금액이다.
     * lastYearMonth 는 그 달(YYYYMM), lastDealCount 는 그 달의 거래 수다. 비슷한 면적끼리 합쳐 평균을 낼 때 쓴다.
     */
    @Query(nativeQuery = true, value = """
            with a as (
                select s.building_id, s.exclusive_area, count(*) as deal_count, max(s.deal_year_month) as last_year_month
                from sale_transaction s
                where s.building_id in (:buildingIds) and not s.is_canceled and s.exclusive_area is not null
                group by s.building_id, s.exclusive_area
            )
            select a.building_id as "buildingId", a.exclusive_area as "exclusiveArea",
                   a.deal_count as "dealCount", avg(s.deal_amount) as "avgAmount",
                   a.last_year_month as "lastYearMonth", count(*) as "lastDealCount"
            from a
            join sale_transaction s on s.building_id = a.building_id and s.exclusive_area = a.exclusive_area
                                   and s.deal_year_month = a.last_year_month and not s.is_canceled
            group by a.building_id, a.exclusive_area, a.deal_count, a.last_year_month
            order by a.building_id, a.exclusive_area
            """)
    List<AreaPriceRow> findAreaPricesByBuildingIds(@Param("buildingIds") List<Long> buildingIds);

    /** findAreaPricesByBuildingIds 의 한 줄. */
    interface AreaPriceRow {
        Long getBuildingId();

        BigDecimal getExclusiveArea();

        Long getDealCount();

        BigDecimal getAvgAmount();

        String getLastYearMonth();

        Long getLastDealCount();
    }

    /** findLatestTradesByBuildingIds 의 한 줄. */
    interface LatestTradeRow {
        Long getBuildingId();

        Integer getDealAmount();

        LocalDate getDealDate();

        BigDecimal getExclusiveArea();
    }
}
