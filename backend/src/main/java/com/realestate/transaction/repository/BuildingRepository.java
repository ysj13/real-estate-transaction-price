package com.realestate.transaction.repository;

import com.realestate.transaction.domain.Building;
import java.math.BigDecimal;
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
     * 대표 평형대와 가격은 MapPriceRepository.findRegionPrices 로 따로 구한다. searchRegions 가 같은 집계를 SQL 안에 갖고 있다.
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
     * 이름에 검색어가 든 시군구와 법정동. 그 주거 형태의 좌표가 있는 건물이 하나라도 있는 지역만 나온다.
     * 띄어쓰기와 대소문자를 무시한다. 이름이 검색어로 시작하는 것(띄어 쓴 뒤 낱말이 검색어로 시작해도 같다)을 먼저,
     * 그 안에서는 시군구, 건물이 많은 곳 순이다.
     * dong 은 findDongAggregates 와 같은 집계다. 검색에 나오는 지역과 지도의 지역 요약이 같아야 하므로 조건을 바꾸면 두 곳을 같이 바꾼다.
     * 시군구 이름에서 시도를 떼는 규칙도 지역 요약 쪽(RegionSummaryService)과 같다.
     *
     * @param contains            like 꼴: 검색어가 어디든 들어 있음 (%검색어%)
     * @param startsWith          like 꼴: 검색어로 시작함 (검색어%)
     * @param startsWithAfterSpace like 꼴: 띄어 쓴 뒤 낱말이 검색어로 시작함 (% 검색어%)
     */
    @Query(nativeQuery = true, value = """
            with dong as (
                select b.sigungu_code, min(t.name) as sigungu_name, b.legal_dong_code,
                       min(b.legal_dong_name) as legal_dong_name,
                       count(*) as building_count, sum(b.latitude) as latitude_sum, sum(b.longitude) as longitude_sum
                from building b
                left join collection_target t on t.sigungu_code = b.sigungu_code
                where b.housing_type in (:housingTypes) and b.latitude is not null
                group by b.sigungu_code, b.legal_dong_code
            ), region as (
                select 'DONG' as unit, sigungu_code || legal_dong_code as code, legal_dong_name as name,
                       sigungu_name as parent_name, building_count,
                       latitude_sum / building_count as latitude, longitude_sum / building_count as longitude
                from dong
                union all
                select 'SIGUNGU', sigungu_code,
                       coalesce(substr(min(sigungu_name), strpos(min(sigungu_name), ' ') + 1), sigungu_code),
                       nullif(split_part(min(sigungu_name), ' ', 1), ''), sum(building_count),
                       sum(latitude_sum) / sum(building_count), sum(longitude_sum) / sum(building_count)
                from dong
                group by sigungu_code
            )
            select unit as "unit", code as "code", name as "name", parent_name as "parentName",
                   round(latitude, 6) as "latitude", round(longitude, 6) as "longitude"
            from region
            where replace(name, ' ', '') ilike :contains
            order by (replace(name, ' ', '') ilike :startsWith or name ilike :startsWithAfterSpace) desc,
                     (unit = 'SIGUNGU') desc, building_count desc, code
            limit :limit
            """)
    List<RegionSearchRow> searchRegions(@Param("housingTypes") Set<String> housingTypes, @Param("contains") String contains,
                                        @Param("startsWith") String startsWith,
                                        @Param("startsWithAfterSpace") String startsWithAfterSpace, @Param("limit") int limit);

    /**
     * 이름에 검색어가 든 그 주거 형태의 좌표가 있는 건물. 이름은 보여 주는 이름(대장 건물명, 없으면 실거래 단지명)이다.
     * 띄어쓰기와 대소문자를 무시하고, 이름이 없는 건물은 나오지 않는다.
     * 이름이 검색어로 시작하는 것을 먼저, 그 안에서는 세대수가 많은 순이다.
     * 검색어가 세 글자 이상이면 색인(idx_building_display_name_trigram)으로 그 건물만 찾는다.
     * 그보다 짧으면 색인이 걸러 주지 못해 그 주거 형태의 건물을 모두 읽어 이름을 비교하므로 느리다.
     * 색인은 replace(display_name, ' ', '') 식에 걸려 있으므로 이 조건의 식을 바꾸면 색인도 같이 바꾼다.
     *
     * @param contains   like 꼴: 검색어가 어디든 들어 있음 (%검색어%)
     * @param startsWith like 꼴: 검색어로 시작함 (검색어%)
     */
    @Query(nativeQuery = true, value = """
            select b.id as "id", b.display_name as "name", t.name as "regionName", b.legal_dong_name as "legalDongName"
            from building b
            left join collection_target t on t.sigungu_code = b.sigungu_code
            where b.housing_type in (:housingTypes) and b.latitude is not null and replace(b.display_name, ' ', '') ilike :contains
            order by (replace(b.display_name, ' ', '') ilike :startsWith) desc, b.household_count desc nulls last, b.display_name, b.id
            limit :limit
            """)
    List<BuildingSearchRow> searchBuildings(@Param("housingTypes") Set<String> housingTypes, @Param("contains") String contains,
                                            @Param("startsWith") String startsWith, @Param("limit") int limit);

    /** searchRegions 의 한 줄. unit 은 SIGUNGU 또는 DONG. parentName 은 모르면 null. */
    interface RegionSearchRow {
        String getUnit();

        String getCode();

        String getName();

        String getParentName();

        BigDecimal getLatitude();

        BigDecimal getLongitude();
    }

    /** searchBuildings 의 한 줄. regionName 은 수집 대상에 없는 시군구면 null. */
    interface BuildingSearchRow {
        Long getId();

        String getName();

        String getRegionName();

        String getLegalDongName();
    }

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
}
