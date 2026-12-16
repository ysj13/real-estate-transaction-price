package com.realestate.transaction.repository;

import com.realestate.transaction.domain.TradeSource;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TradeSourceRepository extends JpaRepository<TradeSource, Long> {

    /** 실거래가를 수집할 때 이미 연결된 단지 코드인지 찾는다. (housingType, sourceSeq) 는 유일하다. */
    Optional<TradeSource> findByHousingTypeAndSourceSeq(String housingType, String sourceSeq);
}
