package com.realestate.transaction.repository;

import com.realestate.transaction.domain.Building;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 건물 조회. 외부 데이터로 건물을 찾을 때는 TradeSourceRepository(aptSeq),
 * BuildingAddressRepository(PNU, 도로명 키)를 쓴다.
 */
public interface BuildingRepository extends JpaRepository<Building, Long> {

    /** 한 법정동의 건물 목록. 예: sggCd=11680, umdNm=자곡동. 정렬은 서비스에서 한다. */
    List<Building> findBySggCdAndUmdNm(String sggCd, String umdNm);

    /** 한 시군구의 법정동별 건물 수. DB 정렬 규칙(en_US)은 한글 순서와 달라서 정렬은 서비스에서 한다. */
    @Query("""
            select b.umdNm as umdNm, count(b) as buildingCount
            from Building b
            where b.sggCd = :sggCd
            group by b.umdNm
            """)
    List<DongCountRow> countBySggCdGroupByUmdNm(@Param("sggCd") String sggCd);

    /** countBySggCdGroupByUmdNm 의 한 줄. 별칭 이름과 getter 이름이 맞아야 한다. */
    interface DongCountRow {
        String getUmdNm();

        Long getBuildingCount();
    }
}
