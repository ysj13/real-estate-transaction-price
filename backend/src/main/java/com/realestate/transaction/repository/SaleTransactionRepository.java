package com.realestate.transaction.repository;

import com.realestate.transaction.domain.SaleTransaction;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SaleTransactionRepository extends JpaRepository<SaleTransaction, Long> {

    /** 한 건물의 거래를 최근 계약일 순으로 조회한다. 건수는 Pageable 로 제한한다. */
    List<SaleTransaction> findByBuildingIdOrderByDealDateDesc(Long buildingId, Pageable pageable);

    /** 월별 전체 교체를 위해 한 시군구의 한 계약월 거래를 모두 지운다. 지운 건수를 돌려준다. */
    long deleteBySggCdAndDealYm(String sggCd, String dealYm);
}
