package com.realestate.transaction.collection;

import com.realestate.transaction.domain.HousingType;
import java.util.Arrays;

/**
 * 받아 오는 국토교통부 매매 실거래가 API. 주거 형태마다 API 가 따로 있고 하루 호출 한도도 따로다.
 * 상수 이름({@link #name()})이 raw.api_response.source 와 collection_job.source 에 그대로 들어간다.
 * 주거 형태를 더 받으려면 그 API 의 활용신청을 하고 여기에 한 줄을 더한다.
 */
public enum TradeSource {

    /** 아파트 매매 실거래가 상세 자료. 법정동 코드와 본번·부번을 준다 */
    MOLIT_APARTMENT_TRADE(HousingType.APT,
            "https://apis.data.go.kr/1613000/RTMSDataSvcAptTradeDev/getRTMSDataSvcAptTradeDev"),

    /** 오피스텔 매매 실거래가 자료. 법정동 이름과 지번만 준다 */
    MOLIT_OFFICETEL_TRADE(HousingType.OFFI,
            "https://apis.data.go.kr/1613000/RTMSDataSvcOffiTrade/getRTMSDataSvcOffiTrade"),

    /** 연립·다세대 매매 실거래가 자료. 법정동 이름과 지번만 준다 */
    MOLIT_ROW_HOUSE_TRADE(HousingType.ROW,
            "https://apis.data.go.kr/1613000/RTMSDataSvcRHTrade2/getRTMSDataSvcRHTrade2");

    private final HousingType housingType;
    private final String endpoint;

    TradeSource(HousingType housingType, String endpoint) {
        this.housingType = housingType;
        this.endpoint = endpoint;
    }

    /** 이 API 의 거래가 붙는 주거 형태. */
    public HousingType housingType() {
        return housingType;
    }

    String endpoint() {
        return endpoint;
    }

    /**
     * 그 주거 형태의 거래를 주는 API.
     *
     * @throws IllegalArgumentException 그 주거 형태의 API 를 아직 받지 않을 때
     */
    public static TradeSource of(HousingType housingType) {
        return Arrays.stream(values())
                .filter(source -> source.housingType == housingType)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("거래를 받지 않는 주거 형태입니다: " + housingType));
    }
}
