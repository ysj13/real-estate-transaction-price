package com.realestate.transaction.repository;

import com.realestate.transaction.domain.RentTransaction;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RentTransactionRepository extends JpaRepository<RentTransaction, Long> {

    /** 한 건물의 전세·월세 거래를 최근 계약일 순으로 모두 조회한다. 같은 날이면 나중에 저장된 것부터. */
    List<RentTransaction> findByBuildingIdOrderByDealDateDescIdDesc(Long buildingId);
}
