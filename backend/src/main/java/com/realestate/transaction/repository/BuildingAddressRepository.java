package com.realestate.transaction.repository;

import com.realestate.transaction.domain.BuildingAddress;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 주소로 건물을 찾는다. 한 주소에 건물이 여럿일 수 있어 목록으로 돌려준다.
 * 실거래가를 처음 보는 단지에 붙일 때는 PNU 를 먼저, 못 찾으면 도로명 키로 찾는다 (docs/erd.md).
 */
public interface BuildingAddressRepository extends JpaRepository<BuildingAddress, Long> {

    List<BuildingAddress> findByPnu(String pnu);

    List<BuildingAddress> findByRoadKey(String roadKey);

    List<BuildingAddress> findByBuildingId(Long buildingId);
}
