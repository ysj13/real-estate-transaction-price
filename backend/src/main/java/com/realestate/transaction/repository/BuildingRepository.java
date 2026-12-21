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

    /** 한 법정동의 건물 목록. 예: sigunguCode=11680, legalDongName=자곡동. 정렬은 서비스에서 한다. */
    List<Building> findBySigunguCodeAndLegalDongName(String sigunguCode, String legalDongName);

    /** 한 시군구의 법정동별 건물 수. DB 정렬 규칙(en_US)은 한글 순서와 달라서 정렬은 서비스에서 한다. */
    @Query("""
            select b.legalDongName as legalDongName, count(b) as buildingCount
            from Building b
            where b.sigunguCode = :sigunguCode
            group by b.legalDongName
            """)
    List<DongCountRow> countBySigunguCodeGroupByLegalDongName(@Param("sigunguCode") String sigunguCode);

    /** 시도와 시군구 이름 (예: 서울특별시 서초구). 수집 대상에 없는 코드면 비어 있다. */
    @Query(value = "select name from collection_target where sigungu_code = :sigunguCode", nativeQuery = true)
    Optional<String> findRegionName(@Param("sigunguCode") String sigunguCode);

    /** countBySigunguCodeGroupByLegalDongName 의 한 줄. 별칭 이름과 getter 이름이 맞아야 한다. */
    interface DongCountRow {
        String getLegalDongName();

        Long getBuildingCount();
    }
}
