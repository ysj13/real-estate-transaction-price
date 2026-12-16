package com.realestate.transaction.repository;

import com.realestate.transaction.domain.SaleTransaction;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SaleTransactionRepository extends JpaRepository<SaleTransaction, Long> {

    /** 한 건물의 거래를 최근 계약일 순으로 조회한다. 같은 날이면 나중에 저장된 것부터. 건수는 Pageable 로 제한한다. */
    List<SaleTransaction> findByBuildingIdOrderByDealDateDescIdDesc(Long buildingId, Pageable pageable);

    /** 월별 전체 교체를 위해 한 시군구의 한 계약월 거래를 모두 지운다. 지운 건수를 돌려준다. */
    long deleteBySggCdAndDealYm(String sggCd, String dealYm);

    /** 한 건물의 거래에 나온 전용면적을 중복 없이 작은 순으로 조회한다. 해제된 거래도 포함한다. */
    @Query("""
            select distinct s.exclusiveArea from SaleTransaction s
            where s.building.id = :buildingId and s.exclusiveArea is not null
            order by s.exclusiveArea
            """)
    List<BigDecimal> findDistinctAreasByBuildingId(@Param("buildingId") Long buildingId);

    /**
     * 한 건물의 월별·전용면적별 평균 거래가. 해제된 거래는 뺀다.
     * dealYm 은 수집할 때 요청한 계약년월이라 계약일의 연월과 같다.
     */
    @Query("""
            select s.dealYm as dealYm, s.exclusiveArea as area,
                   avg(s.dealAmount) as avgAmount, count(s) as dealCount
            from SaleTransaction s
            where s.building.id = :buildingId and s.canceled = false and s.exclusiveArea is not null
            group by s.dealYm, s.exclusiveArea
            order by s.dealYm, s.exclusiveArea
            """)
    List<MonthlyPriceRow> findMonthlyPrices(@Param("buildingId") Long buildingId);

    /** findMonthlyPrices 의 한 줄. 별칭 이름과 getter 이름이 맞아야 한다. */
    interface MonthlyPriceRow {
        String getDealYm();

        BigDecimal getArea();

        Double getAvgAmount();

        Long getDealCount();
    }
}
