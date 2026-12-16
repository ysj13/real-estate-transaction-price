package com.realestate.transaction.repository;

import com.realestate.transaction.domain.Building;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 건물 조회. 외부 데이터로 건물을 찾을 때는 TradeSourceRepository(aptSeq),
 * BuildingAddressRepository(PNU, 도로명 키)를 쓴다.
 */
public interface BuildingRepository extends JpaRepository<Building, Long> {

    /** 한 법정동의 건물 목록. 예: sggCd=11680, umdNm=자곡동 */
    List<Building> findBySggCdAndUmdNmOrderByName(String sggCd, String umdNm);
}
