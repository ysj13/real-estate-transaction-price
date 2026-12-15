package com.realestate.transaction.repository;

import com.realestate.transaction.domain.Building;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BuildingRepository extends JpaRepository<Building, Long> {

    /** 수집할 때 이미 저장된 건물인지 찾는다. (housingType, sourceSeq) 는 유일하다. */
    Optional<Building> findByHousingTypeAndSourceSeq(String housingType, String sourceSeq);

    /** 한 법정동의 건물 목록. 예: sggCd=11680, umdNm=자곡동 */
    List<Building> findBySggCdAndUmdNmOrderByName(String sggCd, String umdNm);
}
