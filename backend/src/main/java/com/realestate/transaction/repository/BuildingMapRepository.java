package com.realestate.transaction.repository;

import com.realestate.transaction.domain.BuildingMap;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BuildingMapRepository extends JpaRepository<BuildingMap, Long> {

    /** 한 시군구 건물들의 지도 정보. 좌표가 없는 건물은 빠진다. */
    @Query("""
            select m from BuildingMap m
            join Building b on b.id = m.buildingId
            where b.sigunguCode = :sigunguCode
            """)
    List<BuildingMap> findBySigunguCode(@Param("sigunguCode") String sigunguCode);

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

    /** findRegionBoundariesBySigungu 의 한 줄. */
    interface RegionBoundaryRow {
        String getCode();

        String getLevel();

        String getName();

        String getBoundary();
    }
}
