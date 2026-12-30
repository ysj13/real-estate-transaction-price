package com.realestate.transaction.domain;

/**
 * 지도에 가격을 적는 거래 유형. 마커의 가격을 어느 거래로 낼지 고른다.
 * 지역 요약은 가격을 숫자 하나로 적으므로 매매와 전세만 받는다 (월세는 가격이 보증금과 월세 둘이다).
 */
public enum DealKind {

    /** 매매. 가격은 거래금액이다 */
    SALE,

    /** 전세. 월세가 0 인 전월세 거래이고, 가격은 보증금이다 */
    JEONSE,

    /** 월세. 월세가 0 보다 큰 전월세 거래이고, 가격은 보증금과 월세 둘이다 */
    MONTHLY_RENT
}
