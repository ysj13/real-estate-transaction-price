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
            where b.sggCd = :sggCd
            """)
    List<BuildingMap> findBySggCd(@Param("sggCd") String sggCd);
}
