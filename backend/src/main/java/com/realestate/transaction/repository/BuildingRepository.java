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

    /** 좌표가 있는 건물 수. */
    long countByLatitudeIsNotNull();

    /** 좌표가 있는 건물의 번호를 작은 순으로 limit 개, offset 개를 건너뛰고 읽는다. 주소 목록(sitemap)을 나눠 만드는 데 쓴다. */
    @Query(nativeQuery = true, value = "select id from building where latitude is not null order by id limit :limit offset :offset")
    List<Long> findIdsWithCoordinates(@Param("limit") int limit, @Param("offset") long offset);

    /** 한 건물의 경계(GeoJSON 문자열). 값이 커서 엔티티에 두지 않고 여기서만 읽는다. 건물이 없거나 경계가 없으면 null. */
    @Query(nativeQuery = true, value = "select cast(boundary as text) from building where id = :buildingId")
    String findBoundaryById(@Param("buildingId") Long buildingId);

    /** 시도와 시군구 이름 (예: 서울특별시 서초구, 경기도 수원시 장안구). 법정동(legal_dong)에 없는 시군구 코드면 비어 있다. */
    @Query(nativeQuery = true, value = """
            select sido_name || ' ' || sigungu_display_name from legal_dong
            where sigungu_code = :sigunguCode and legal_dong_code = '00000' and sigungu_name is not null
            """)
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
     * 법정동별 그 주거 형태의 건물 수와 좌표 합. 좌표가 있는 건물만 센다. 시군구·시도는 이 결과를 더해서 만든다 (RegionAggregates).
     * 대표 평형대와 가격은 MapPriceRepository.findRegionPrices 로 따로 구한다.
     */
    @Query(nativeQuery = true, value = """
            select b.sigungu_code as "sigunguCode", min(sigungu.sido_name) as "sidoName", min(sigungu.sigungu_display_name) as "sigunguName",
                   b.legal_dong_code as "legalDongCode", min(b.legal_dong_name) as "legalDongName",
                   count(*) as "buildingCount", sum(b.latitude) as "latitudeSum", sum(b.longitude) as "longitudeSum"
            from building b
            left join legal_dong sigungu on sigungu.sigungu_code = b.sigungu_code and sigungu.legal_dong_code = '00000'
            where b.housing_type in (:housingTypes) and b.latitude is not null
            group by b.sigungu_code, b.legal_dong_code
            """)
    List<DongAggregateRow> findDongAggregates(@Param("housingTypes") Set<String> housingTypes);

    /**
     * 이름에 검색어가 든 그 주거 형태의 좌표가 있는 건물. 이름은 보여 주는 이름(대장 건물명, 없으면 실거래 단지명)이다.
     * 띄어쓰기와 대소문자를 무시하고, 이름이 없는 건물은 나오지 않는다.
     * 이름이 검색어로 시작하는 것을 먼저, 그 안에서는 지도 중심에서 가까운 순(중심이 null 이면 이 기준은 건너뛴다), 세대수가 많은 순이다.
     * 검색어의 두 글자 조각을 모두 가진 이름을 색인(idx_building_display_name_bigram)으로 추리고, 그 안에서 like 로 확인한다.
     * 색인은 name_bigrams(replace(display_name, ' ', '')) 식에 걸려 있으므로 이 조건의 식을 바꾸면 색인도 같이 바꾼다.
     * 검색어가 한 글자면 조각이 없어 건물을 전부 훑게 되므로 두 글자 이상일 때만 부른다 (SearchService).
     * 거리 식은 SearchService.Center.squaredDistanceTo 와 같다.
     *
     * @param word       띄어쓰기를 뺀 검색어
     * @param contains   like 꼴: 검색어가 어디든 들어 있음 (%검색어%)
     * @param startsWith like 꼴: 검색어로 시작함 (검색어%)
     * @param latitude   지도 중심의 위도. 모르면 null
     * @param longitude  지도 중심의 경도. 모르면 null
     */
    @Query(nativeQuery = true, value = """
            select b.id as "id", b.display_name as "name", sigungu.sido_name || ' ' || sigungu.sigungu_display_name as "regionName", b.legal_dong_name as "legalDongName",
                   b.latitude as "latitude", b.longitude as "longitude"
            from building b
            left join legal_dong sigungu on sigungu.sigungu_code = b.sigungu_code and sigungu.legal_dong_code = '00000'
            where b.housing_type in (:housingTypes) and b.latitude is not null
              and name_bigrams(replace(b.display_name, ' ', '')) @> name_bigrams(cast(:word as text))
              and replace(b.display_name, ' ', '') ilike :contains
            order by (replace(b.display_name, ' ', '') ilike :startsWith) desc,
                     power(cast(b.latitude as double precision) - cast(:latitude as double precision), 2)
                         + power((cast(b.longitude as double precision) - cast(:longitude as double precision))
                                 * cos(radians(cast(:latitude as double precision))), 2) nulls last,
                     b.household_count desc nulls last, b.display_name, b.id
            limit :limit
            """)
    List<BuildingSearchRow> searchBuildings(@Param("housingTypes") Set<String> housingTypes, @Param("word") String word,
                                            @Param("contains") String contains, @Param("startsWith") String startsWith,
                                            @Param("latitude") Double latitude, @Param("longitude") Double longitude,
                                            @Param("limit") int limit);

    /**
     * 그 지역들 안에 있는 그 주거 형태의 좌표와 이름이 있는 건물. 세대수가 많은 순이다.
     *
     * @param sigunguCodes 지역 코드들의 앞 5자리 (시군구 코드). 색인으로 추리는 데 쓴다
     * @param regionCodes  지역 코드들. 시군구는 5자리, 법정동은 시군구 5자리 + 법정동 5자리
     */
    @Query(nativeQuery = true, value = """
            select b.id as "id", b.display_name as "name", sigungu.sido_name || ' ' || sigungu.sigungu_display_name as "regionName", b.legal_dong_name as "legalDongName",
                   b.latitude as "latitude", b.longitude as "longitude"
            from building b
            left join legal_dong sigungu on sigungu.sigungu_code = b.sigungu_code and sigungu.legal_dong_code = '00000'
            where b.housing_type in (:housingTypes) and b.latitude is not null and b.display_name is not null
              and b.sigungu_code in (:sigunguCodes)
              and (b.sigungu_code in (:regionCodes) or b.sigungu_code || b.legal_dong_code in (:regionCodes))
            order by b.household_count desc nulls last, b.display_name, b.id
            limit :limit
            """)
    List<BuildingSearchRow> findLargestInRegions(@Param("housingTypes") Set<String> housingTypes,
                                                 @Param("sigunguCodes") Set<String> sigunguCodes,
                                                 @Param("regionCodes") Set<String> regionCodes, @Param("limit") int limit);

    /**
     * 좌표가 사각형 범위 안에 있는 그 주거 형태의 이름이 있는 건물. 한 점(latitude, longitude)에서 가까운 순이다.
     * 범위는 색인(위도, 경도)으로 추리는 데 쓴다. 거리 식은 searchBuildings 와 같다.
     */
    @Query(nativeQuery = true, value = """
            select b.id as "id", b.display_name as "name", sigungu.sido_name || ' ' || sigungu.sigungu_display_name as "regionName", b.legal_dong_name as "legalDongName",
                   b.latitude as "latitude", b.longitude as "longitude"
            from building b
            left join legal_dong sigungu on sigungu.sigungu_code = b.sigungu_code and sigungu.legal_dong_code = '00000'
            where b.housing_type in (:housingTypes) and b.display_name is not null
              and b.latitude between :southLatitude and :northLatitude
              and b.longitude between :westLongitude and :eastLongitude
            order by power(cast(b.latitude as double precision) - :latitude, 2)
                         + power((cast(b.longitude as double precision) - :longitude) * cos(radians(:latitude)), 2),
                     b.id
            limit :limit
            """)
    List<BuildingSearchRow> findNearest(@Param("housingTypes") Set<String> housingTypes,
                                        @Param("latitude") double latitude, @Param("longitude") double longitude,
                                        @Param("southLatitude") BigDecimal southLatitude, @Param("westLongitude") BigDecimal westLongitude,
                                        @Param("northLatitude") BigDecimal northLatitude, @Param("eastLongitude") BigDecimal eastLongitude,
                                        @Param("limit") int limit);

    /** 검색 결과에 넣을 건물 한 줄. regionName 은 시도와 시군구 이름이고, 법정동(legal_dong)에 없는 시군구면 null. */
    interface BuildingSearchRow {
        Long getId();

        String getName();

        String getRegionName();

        String getLegalDongName();

        BigDecimal getLatitude();

        BigDecimal getLongitude();
    }

    /** findAreaTypes 의 한 줄. supplyArea 는 없으면 null. */
    interface AreaTypeRow {
        BigDecimal getExclusiveArea();

        BigDecimal getSupplyArea();

        Integer getHouseholdCount();
    }

    /** findDongAggregates 의 한 줄. sidoName 과 sigunguName("강남구", "수원시 장안구")은 법정동(legal_dong)에 없는 시군구면 null. */
    interface DongAggregateRow {
        String getSigunguCode();

        String getSidoName();

        String getSigunguName();

        String getLegalDongCode();

        String getLegalDongName();

        Long getBuildingCount();

        BigDecimal getLatitudeSum();

        BigDecimal getLongitudeSum();
    }
}
