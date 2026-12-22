package com.realestate.transaction.repository;

import com.realestate.transaction.domain.Building;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 건물 조회. 외부 데이터로 건물을 찾을 때는 TradeSourceRepository(aptSeq),
 * BuildingAddressRepository(PNU, 도로명 키)를 쓴다.
 */
public interface BuildingRepository extends JpaRepository<Building, Long> {

    /** 시도와 시군구 이름 (예: 서울특별시 서초구). 수집 대상에 없는 코드면 비어 있다. */
    @Query(value = "select name from collection_target where sigungu_code = :sigunguCode", nativeQuery = true)
    Optional<String> findRegionName(@Param("sigunguCode") String sigunguCode);

    /** 단지의 평형별 세대수와 공급면적 (건축물대장 기준). 전용면적이 작은 순. 대장에서 못 찾은 단지는 빈 목록. */
    @Query(nativeQuery = true, value = """
            select exclusive_area as "exclusiveArea", supply_area as "supplyArea", household_count as "householdCount"
            from building_area_type
            where building_id = :buildingId
            order by exclusive_area
            """)
    List<AreaTypeRow> findAreaTypes(@Param("buildingId") Long buildingId);

    /** findAreaTypes 의 한 줄. supplyArea 는 없으면 null. */
    interface AreaTypeRow {
        java.math.BigDecimal getExclusiveArea();

        java.math.BigDecimal getSupplyArea();

        Integer getHouseholdCount();
    }
}
