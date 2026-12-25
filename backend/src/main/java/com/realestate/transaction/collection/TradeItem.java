package com.realestate.transaction.collection;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/**
 * 국토교통부 실거래가 API(매매, 전월세)의 응답 항목 1건. 받는 API 들({@link TradeSource})의 항목 필드를 모두 담는다.
 * API 마다 주는 필드가 달라서 안 주는 필드는 null 이다 (예: 단지명은 아파트가 aptNm, 오피스텔이 offiNm, 연립·다세대가 mhouseNm 으로 준다).
 * 필드 이름은 외부 응답 그대로이고 값도 받은 문자열 그대로다 (빈 값은 공백 한 칸, 금액은 쉼표 포함).
 * 외부 이름을 쓰는 곳은 이 클래스와 변환 코드뿐이다. 엔티티와 화면용 응답에는 쓰지 않는다.
 * 명세에 없던 필드가 새로 오면 unknownFields 에 담아 원본 저장 때 함께 남긴다.
 * 원본으로 저장할 때 null 인 필드는 뺀다. 그 API 가 주지 않은 필드라서 원본에 없던 것이다.
 * 각 필드의 뜻과 우리 컬럼의 대응은 docs/api-verification.md 에 있다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TradeItem(
        String aptDong,
        String aptNm,
        String aptSeq,
        String bonbun,
        String bubun,
        String buildYear,
        String buyerGbn,
        String cdealDay,
        String cdealType,
        String contractTerm,
        String contractType,
        String dealAmount,
        String dealDay,
        String dealMonth,
        String dealYear,
        String dealingGbn,
        String deposit,
        String estateAgentSggNm,
        String excluUseAr,
        String floor,
        String houseType,
        String jibun,
        String landAr,
        String landCd,
        String landLeaseholdGbn,
        String mhouseNm,
        String monthlyRent,
        String offiNm,
        String preDeposit,
        String preMonthlyRent,
        String rgstDate,
        String roadNm,
        String roadNmBonbun,
        String roadNmBubun,
        String roadNmCd,
        String roadNmSeq,
        String roadNmSggCd,
        String roadNmbCd,
        String sggCd,
        String sggNm,
        String slerGbn,
        String umdCd,
        String umdNm,
        String useRRRight,
        @JsonAnySetter @JsonAnyGetter Map<String, String> unknownFields
) {
}
