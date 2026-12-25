package com.realestate.transaction.domain;

/**
 * 지도에 가격을 적는 거래 유형. 마커와 지역 요약의 가격을 어느 거래로 낼지 고른다.
 * 월세는 가격이 보증금과 월세 둘이라 지도에 한 숫자로 적을 수 없어 여기에 없다 (건물의 전월세 목록에는 나온다).
 */
public enum DealKind {

    /** 매매. 가격은 거래금액이다 */
    SALE,

    /** 전세. 월세가 0 인 전월세 거래이고, 가격은 보증금이다 */
    JEONSE
}
