package com.realestate.transaction.repository;

import com.realestate.transaction.domain.SaleTransaction;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SaleTransactionRepository extends JpaRepository<SaleTransaction, Long> {

    /** 한 건물의 거래를 최근 계약일 순으로 모두 조회한다. 같은 날이면 나중에 저장된 것부터. */
    List<SaleTransaction> findByBuildingIdOrderByDealDateDescIdDesc(Long buildingId);

    /** 한 건물의 거래에 나온 전용면적을 중복 없이 작은 순으로 조회한다. 해제된 거래도 포함한다. */
    @Query("""
            select distinct s.exclusiveArea from SaleTransaction s
            where s.buildingId = :buildingId and s.exclusiveArea is not null
            order by s.exclusiveArea
            """)
    List<BigDecimal> findDistinctAreasByBuildingId(@Param("buildingId") Long buildingId);

    /**
     * 좌표가 사각형 범위 안에 있는 그 주거 형태 건물들의 전용면적별 거래 요약. 해제된 거래는 뺀다.
     * 건물을 고르는 조건은 BuildingRepository.findInBounds 와 같다. 건물 번호를 넘겨받지 않으므로 범위 안 건물이 많아도 된다.
     * dealCount 는 그 면적의 전체 거래 수, avgAmount 는 그 면적이 마지막으로 거래된 달의 평균 금액이다.
     * lastYearMonth 는 그 달(YYYYMM), lastDealCount 는 그 달의 거래 수다. 비슷한 면적끼리 합쳐 평균을 낼 때 쓴다.
     * 마지막 계약일이 든 달의 첫날부터의 거래가 곧 그 달의 거래다 (그보다 늦은 거래는 없다).
     */
    @Query(nativeQuery = true, value = """
            with a as (
                select s.building_id, s.exclusive_area, count(*) as deal_count, max(s.deal_date) as last_date
                from sale_transaction s
                join building b on b.id = s.building_id
                where b.housing_type in (:housingTypes)
                  and b.latitude between :southLatitude and :northLatitude
                  and b.longitude between :westLongitude and :eastLongitude
                  and not s.is_canceled and s.exclusive_area is not null
                group by s.building_id, s.exclusive_area
            )
            select a.building_id as "buildingId", a.exclusive_area as "exclusiveArea",
                   a.deal_count as "dealCount", avg(s.deal_amount) as "avgAmount",
                   to_char(a.last_date, 'YYYYMM') as "lastYearMonth", count(*) as "lastDealCount"
            from a
            join sale_transaction s on s.building_id = a.building_id and s.exclusive_area = a.exclusive_area
                                   and s.deal_date >= cast(date_trunc('month', a.last_date) as date) and not s.is_canceled
            group by a.building_id, a.exclusive_area, a.deal_count, a.last_date
            order by a.building_id, a.exclusive_area
            """)
    List<AreaPriceRow> findAreaPricesInBounds(
            @Param("housingTypes") Set<String> housingTypes,
            @Param("southLatitude") BigDecimal southLatitude,
            @Param("westLongitude") BigDecimal westLongitude,
            @Param("northLatitude") BigDecimal northLatitude,
            @Param("eastLongitude") BigDecimal eastLongitude);

    /** findAreaPricesInBounds 의 한 줄. */
    interface AreaPriceRow {
        Long getBuildingId();

        BigDecimal getExclusiveArea();

        Long getDealCount();

        BigDecimal getAvgAmount();

        String getLastYearMonth();

        Long getLastDealCount();
    }
}
