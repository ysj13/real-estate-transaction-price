package com.realestate.transaction.repository;

import com.realestate.transaction.domain.Building;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 건물 조회. 주거 형태(housingTypes)는 HousingType 의 이름들로 받는다. */
public interface BuildingRepository extends JpaRepository<Building, Long> {

    /** 좌표가 사각형 범위 안에 있는 그 주거 형태의 건물들. 경계선 위의 건물도 포함한다. 좌표가 없는 건물은 빠진다. */
    @Query("""
            select b from Building b
            where b.housingType in :housingTypes
              and b.latitude between :southLatitude and :northLatitude
              and b.longitude between :westLongitude and :eastLongitude
            """)
    List<Building> findInBounds(
            @Param("housingTypes") Set<String> housingTypes,
            @Param("southLatitude") BigDecimal southLatitude,
            @Param("westLongitude") BigDecimal westLongitude,
            @Param("northLatitude") BigDecimal northLatitude,
            @Param("eastLongitude") BigDecimal eastLongitude);

    /** 한 건물의 경계(GeoJSON 문자열). 값이 커서 엔티티에 두지 않고 여기서만 읽는다. 건물이 없거나 경계가 없으면 null. */
    @Query(nativeQuery = true, value = "select cast(boundary as text) from building where id = :buildingId")
    String findBoundaryById(@Param("buildingId") Long buildingId);

    /** 시도와 시군구 이름 (예: 서울특별시 서초구). 수집 대상에 없는 코드면 비어 있다. */
    @Query(value = "select name from collection_target where sigungu_code = :sigunguCode", nativeQuery = true)
    Optional<String> findRegionName(@Param("sigunguCode") String sigunguCode);

    /** 건물의 평형별 세대수와 공급면적 (건축물대장 기준). 전용면적이 작은 순. 평형이 없는 건물은 빈 목록. */
    @Query(nativeQuery = true, value = """
            select exclusive_area as "exclusiveArea", supply_area as "supplyArea", household_count as "householdCount"
            from building_area_type
            where building_id = :buildingId
            order by exclusive_area
            """)
    List<AreaTypeRow> findAreaTypes(@Param("buildingId") Long buildingId);

    /**
     * 법정동별 그 주거 형태의 건물 수와 좌표 합. 좌표가 있는 건물만 센다. 시군구·시도 요약은 이 결과를 더해서 만든다.
     * 대표 평형대와 가격은 findRegionPrices 로 따로 구한다. SearchService 의 지역 검색이 같은 집계를 SQL 안에 갖고 있다.
     */
    @Query(nativeQuery = true, value = """
            select b.sigungu_code as "sigunguCode", min(t.name) as "sigunguName",
                   b.legal_dong_code as "legalDongCode", min(b.legal_dong_name) as "legalDongName",
                   count(*) as "buildingCount", sum(b.latitude) as "latitudeSum", sum(b.longitude) as "longitudeSum"
            from building b
            left join collection_target t on t.sigungu_code = b.sigungu_code
            where b.housing_type in (:housingTypes) and b.latitude is not null
            group by b.sigungu_code, b.legal_dong_code
            """)
    List<DongAggregateRow> findDongAggregates(@Param("housingTypes") Set<String> housingTypes);

    /**
     * 지역마다 대표 평형대와 그 가격. 지역은 시군구 코드 + 법정동 코드의 앞 regionCodeLength 자리로 묶는다
     * (2 는 시도, 5 는 시군구, 10 은 법정동). 그 주거 형태의 좌표가 있는 건물만 센다.
     * 평형대(전용면적의 정수 부분, 예: 84)는 세대수와 가격 모두 건축물대장의 전용면적(building_area_type)으로 정한다.
     * 거래는 넣을 때 붙여 둔 평형을 따라간다.
     * <ul>
     *   <li>세대수는 대장의 평형별 세대수를 그대로 더한 값이라 거래가 한 번도 없는 평형도 센다.</li>
     *   <li>가격은 since 이후 거래를 건물별로 평균하고 그 값을 다시 평균한 것이다 (만원, 반올림).
     *       해제된 거래와 평형에 붙지 못한 거래는 뺀다.</li>
     *   <li>대표 평형대는 since 이후 거래가 있는 평형대 중 세대수가 가장 많은 것이다.
     *       세대수가 같으면 거래한 건물이 많은 쪽, 그다음은 작은 평형.</li>
     * </ul>
     * since 이후 거래가 없는 지역은 결과에 없다.
     */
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

    /** findAreaTypes 의 한 줄. supplyArea 는 없으면 null. */
    interface AreaTypeRow {
        BigDecimal getExclusiveArea();

        BigDecimal getSupplyArea();

        Integer getHouseholdCount();
    }

    /** findDongAggregates 의 한 줄. sigunguName 은 "서울특별시 강남구" 처럼 시도 이름이 앞에 붙어 있고, 수집 대상에 없으면 null. */
    interface DongAggregateRow {
        String getSigunguCode();

        String getSigunguName();

        String getLegalDongCode();

        String getLegalDongName();

        Long getBuildingCount();

        BigDecimal getLatitudeSum();

        BigDecimal getLongitudeSum();
    }

    /** findRegionPrices 의 한 줄. */
    interface RegionPriceRow {
        String getRegionCode();

        Integer getArea();

        Long getAverageAmount();
    }
}
