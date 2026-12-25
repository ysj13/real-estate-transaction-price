package com.realestate.transaction.repository;

import com.realestate.transaction.domain.DealKind;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 거래 유형에 맞는 가격 조회를 고른다. */
@Component
@RequiredArgsConstructor
public class MapPriceRepositories {

    private final SaleTransactionRepository saleTransactionRepository;
    private final RentTransactionRepository rentTransactionRepository;

    public MapPriceRepository of(DealKind dealKind) {
        return switch (dealKind) {
            case SALE -> saleTransactionRepository;
            case JEONSE -> rentTransactionRepository;
        };
    }
}
