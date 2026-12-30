package com.realestate.transaction.repository;

import com.realestate.transaction.domain.DealKind;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 거래 유형에 맞는 가격 조회를 고른다. 월세는 가격이 둘이라 이 조회가 없다 (RentTransactionRepository.findMonthlyRentsInBounds 를 쓴다). */
@Component
@RequiredArgsConstructor
public class MapPriceRepositories {

    private final SaleTransactionRepository saleTransactionRepository;
    private final RentTransactionRepository rentTransactionRepository;

    public MapPriceRepository of(DealKind dealKind) {
        return switch (dealKind) {
            case SALE -> saleTransactionRepository;
            case JEONSE -> rentTransactionRepository;
            case MONTHLY_RENT -> throw new IllegalArgumentException("월세는 가격 하나로 내는 조회가 없습니다");
        };
    }
}
