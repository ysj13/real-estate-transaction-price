package com.realestate.transaction.repository;

import com.realestate.transaction.domain.BuildingMap;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BuildingMapRepository extends JpaRepository<BuildingMap, Long> {

    /** 좌표가 사각형 범위 안에 있는 건물들의 지도 정보. 경계선 위의 건물도 포함한다. 좌표가 없는 건물은 빠진다. */
    @Query("""
            select m from BuildingMap m
            where m.latitude between :southLatitude and :northLatitude
              and m.longitude between :westLongitude and :eastLongitude
            """)
    List<BuildingMap> findInBounds(
            @Param("southLatitude") BigDecimal southLatitude,
            @Param("westLongitude") BigDecimal westLongitude,
            @Param("northLatitude") BigDecimal northLatitude,
            @Param("eastLongitude") BigDecimal eastLongitude);

    /** 한 건물의 단지 경계(GeoJSON 문자열). 지도 정보가 없거나 경계가 없으면 null. */
    @Query(nativeQuery = true, value = "select cast(m.boundary as text) from building_map m where m.building_id = :buildingId")
    String findBoundaryByBuildingId(@Param("buildingId") Long buildingId);

    /**
     * 한 시군구와 그 안의 법정동 경계. 지역 코드가 시군구 코드로 시작하는 것을 모두 찾는다.
     * region_boundary 는 엔티티 없이 이 쿼리로만 읽는다.
     */
    @Query(nativeQuery = true, value = """
            select r.code as "code", r.level as "level", r.name as "name", cast(r.boundary as text) as "boundary"
            from region_boundary r
            where r.code like concat(:sigunguCode, '%')
            order by r.code
            """)
    List<RegionBoundaryRow> findRegionBoundariesBySigungu(@Param("sigunguCode") String sigunguCode);

    /**
     * 법정동별 단지 수, 좌표 합, 가격 합. 좌표가 있는 단지만 센다. 시군구·시도 요약은 이 결과를 더해서 만든다.
     * 가격은 전용 84㎡대(84 이상 85 미만)의 since 이후 거래를 단지별로 평균한 값이고, 해제된 거래는 뺀다.
     */
    @Query(nativeQuery = true, value = """
            with price as (
                select s.building_id, avg(s.deal_amount) as amount
                from sale_transaction s
                where not s.is_canceled and s.exclusive_area >= 84 and s.exclusive_area < 85 and s.deal_date >= :since
                group by s.building_id
            )
            select b.sigungu_code as "sigunguCode", min(t.name) as "sigunguName",
                   b.legal_dong_code as "legalDongCode", min(b.legal_dong_name) as "legalDongName",
                   count(*) as "buildingCount", sum(m.latitude) as "latitudeSum", sum(m.longitude) as "longitudeSum",
                   count(p.amount) as "pricedCount", sum(p.amount) as "amountSum"
            from building b
            join building_map m on m.building_id = b.id
            left join collection_target t on t.sigungu_code = b.sigungu_code
            left join price p on p.building_id = b.id
            group by b.sigungu_code, b.legal_dong_code
            """)
    List<DongAggregateRow> findDongAggregates(@Param("since") LocalDate since);

    /** findDongAggregates 의 한 줄. sigunguName 은 "서울특별시 강남구" 처럼 시도 이름이 앞에 붙어 있고, 수집 대상에 없으면 null. */
    interface DongAggregateRow {
        String getSigunguCode();

        String getSigunguName();

        String getLegalDongCode();

        String getLegalDongName();

        Long getBuildingCount();

        BigDecimal getLatitudeSum();

        BigDecimal getLongitudeSum();

        Long getPricedCount();

        BigDecimal getAmountSum();
    }

    /** findRegionBoundariesBySigungu 의 한 줄. */
    interface RegionBoundaryRow {
        String getCode();

        String getLevel();

        String getName();

        String getBoundary();
    }
}
