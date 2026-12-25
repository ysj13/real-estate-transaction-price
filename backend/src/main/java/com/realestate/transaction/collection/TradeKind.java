package com.realestate.transaction.collection;

/**
 * 거래 종류. 종류마다 담는 테이블이 다르다.
 * 전세와 월세는 같은 API 가 같이 주고 칸도 같아서 한 종류다 (월세가 0 이면 전세).
 */
public enum TradeKind {

    /** 매매 */
    SALE("sale_transaction"),

    /** 전세·월세 */
    RENT("rent_transaction");

    private final String table;

    TradeKind(String table) {
        this.table = table;
    }

    /** 이 종류의 거래를 담는 테이블 이름. */
    String table() {
        return table;
    }
}
