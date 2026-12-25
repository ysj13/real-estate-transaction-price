package com.realestate.transaction.collection;

import com.realestate.transaction.domain.HousingType;
import java.util.Arrays;

/**
 * 받아 오는 국토교통부 실거래가 API. 거래 종류(매매, 전월세)와 주거 형태마다 API 가 따로 있고 하루 호출 한도도 따로다.
 * 상수 이름({@link #name()})이 raw.api_response.source 와 collection_job.source 에 그대로 들어간다.
 * 주거 형태를 더 받으려면 그 API 의 활용신청을 하고 여기에 한 줄을 더한다.
 */
public enum TradeSource {

    /** 아파트 매매 실거래가 상세 자료. 법정동 코드와 본번·부번을 준다 */
    MOLIT_APARTMENT_TRADE(TradeKind.SALE, HousingType.APT,
            "https://apis.data.go.kr/1613000/RTMSDataSvcAptTradeDev/getRTMSDataSvcAptTradeDev"),

    /** 오피스텔 매매 실거래가 자료. 법정동 이름과 지번만 준다 */
    MOLIT_OFFICETEL_TRADE(TradeKind.SALE, HousingType.OFFI,
            "https://apis.data.go.kr/1613000/RTMSDataSvcOffiTrade/getRTMSDataSvcOffiTrade"),

    /** 연립·다세대 매매 실거래가 자료. 법정동 이름과 지번만 준다 */
    MOLIT_ROW_HOUSE_TRADE(TradeKind.SALE, HousingType.ROW,
            "https://apis.data.go.kr/1613000/RTMSDataSvcRHTrade2/getRTMSDataSvcRHTrade2"),

    /** 아파트 전월세 실거래가 자료. 법정동 이름과 지번만 준다 */
    MOLIT_APARTMENT_RENT(TradeKind.RENT, HousingType.APT,
            "https://apis.data.go.kr/1613000/RTMSDataSvcAptRent/getRTMSDataSvcAptRent"),

    /** 오피스텔 전월세 실거래가 자료 */
    MOLIT_OFFICETEL_RENT(TradeKind.RENT, HousingType.OFFI,
            "https://apis.data.go.kr/1613000/RTMSDataSvcOffiRent/getRTMSDataSvcOffiRent"),

    /** 연립·다세대 전월세 실거래가 자료 */
    MOLIT_ROW_HOUSE_RENT(TradeKind.RENT, HousingType.ROW,
            "https://apis.data.go.kr/1613000/RTMSDataSvcRHRent/getRTMSDataSvcRHRent");

    private final TradeKind kind;

    private final HousingType housingType;
    private final String endpoint;

    TradeSource(TradeKind kind, HousingType housingType, String endpoint) {
        this.kind = kind;
        this.housingType = housingType;
        this.endpoint = endpoint;
    }

    /** 이 API 가 주는 거래의 종류. 담는 테이블을 정한다. */
    public TradeKind kind() {
        return kind;
    }

    /** 이 API 의 거래가 붙는 주거 형태. */
    public HousingType housingType() {
        return housingType;
    }

    String endpoint() {
        return endpoint;
    }

    /**
     * 그 거래 종류와 주거 형태의 거래를 주는 API.
     *
     * @throws IllegalArgumentException 그런 API 를 받지 않을 때
     */
    public static TradeSource of(TradeKind kind, HousingType housingType) {
        return Arrays.stream(values())
                .filter(source -> source.kind == kind && source.housingType == housingType)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("받지 않는 거래입니다: " + kind + " " + housingType));
    }
}
