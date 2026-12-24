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
     * 가격은 findDongAreaBands 로 따로 구한다. SearchService 의 지역 검색이 같은 집계를 SQL 안에 갖고 있다.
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
     * 법정동의 평형대(전용면적의 정수 부분, 예: 84)별 세대수와 가격 합. 그 주거 형태의 좌표가 있는 건물만 센다.
     * 세대수는 건축물대장 기준(building_area_type)인데, 대장과 실거래의 전용면적이 다르게 적힌 건물이 있어서
     * 대장의 평형을 그 건물 실거래 중 가장 가까운 전용면적(1㎡ 미만 차이)에 맞춘 뒤 센다. 맞는 거래가 없는 평형은 세지 않는다.
     * 가격은 since 이후 거래를 건물별로 평균한 값이다. 해제된 거래와 건물에 붙지 못한 거래는 뺀다.
     * 거래는 붙은 건물의 주거 형태로 고른다. 거래를 받은 API 의 주거 형태는 건물과 다를 수 있어서 보지 않는다.
     * 세대수만 있고 거래가 없는 평형대는 pricedCount 가 0, 거래만 있고 대장에 없는 평형대는 households 가 0 이다.
     */
    @Query(nativeQuery = true, value = """
            with households as (
                select b.sigungu_code, b.legal_dong_code, cast(floor(near.exclusive_area) as int) as band,
                       sum(t.household_count) as households
                from building_area_type t
                join building b on b.id = t.building_id
                join lateral (
                    select s.exclusive_area
                    from sale_transaction s
                    where s.building_id = t.building_id
                      and s.exclusive_area > t.exclusive_area - 1 and s.exclusive_area < t.exclusive_area + 1
                    order by abs(s.exclusive_area - t.exclusive_area)
                    limit 1
                ) near on true
                where b.housing_type in (:housingTypes) and b.latitude is not null
                group by b.sigungu_code, b.legal_dong_code, cast(floor(near.exclusive_area) as int)
            ),
            building_price as (
                select b.id, b.sigungu_code, b.legal_dong_code, cast(floor(s.exclusive_area) as int) as band,
                       avg(s.deal_amount) as amount
                from sale_transaction s
                join building b on b.id = s.building_id
                where b.housing_type in (:housingTypes) and b.latitude is not null
                  and not s.is_canceled and s.exclusive_area is not null and s.deal_date >= :since
                group by b.id, cast(floor(s.exclusive_area) as int)
            ),
            price as (
                select sigungu_code, legal_dong_code, band, count(*) as priced_count, sum(amount) as amount_sum
                from building_price
                group by sigungu_code, legal_dong_code, band
            )
            select coalesce(h.sigungu_code, p.sigungu_code) as "sigunguCode",
                   coalesce(h.legal_dong_code, p.legal_dong_code) as "legalDongCode",
                   coalesce(h.band, p.band) as "band",
                   coalesce(h.households, 0) as "households",
                   coalesce(p.priced_count, 0) as "pricedCount",
                   p.amount_sum as "amountSum"
            from households h
            full outer join price p
              on p.sigungu_code = h.sigungu_code and p.legal_dong_code = h.legal_dong_code and p.band = h.band
            """)
    List<DongAreaBandRow> findDongAreaBands(@Param("housingTypes") Set<String> housingTypes, @Param("since") LocalDate since);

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

    /** findDongAreaBands 의 한 줄. amountSum 은 거래가 없으면 null. */
    interface DongAreaBandRow {
        String getSigunguCode();

        String getLegalDongCode();

        Integer getBand();

        Long getHouseholds();

        Long getPricedCount();

        BigDecimal getAmountSum();
    }
}
