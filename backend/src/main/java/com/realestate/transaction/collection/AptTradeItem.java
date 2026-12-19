package com.realestate.transaction.collection;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.util.Map;

/**
 * 국토교통부 아파트 매매 실거래가 상세 자료 API 의 응답 항목 1건.
 * 필드 이름은 외부 응답 그대로이고 값도 받은 문자열 그대로다 (빈 값은 공백 한 칸, 금액은 쉼표 포함).
 * 외부 이름을 쓰는 곳은 이 클래스와 변환 코드뿐이다. 엔티티와 화면용 응답에는 쓰지 않는다.
 * 명세에 없던 필드가 새로 오면 unknownFields 에 담아 원본 저장 때 함께 남긴다.
 * 각 필드의 뜻과 우리 컬럼의 대응은 docs/api-verification.md 에 있다.
 */
public record AptTradeItem(
        String aptDong,
        String aptNm,
        String aptSeq,
        String bonbun,
        String bubun,
        String buildYear,
        String buyerGbn,
        String cdealDay,
        String cdealType,
        String dealAmount,
        String dealDay,
        String dealMonth,
        String dealYear,
        String dealingGbn,
        String estateAgentSggNm,
        String excluUseAr,
        String floor,
        String jibun,
        String landCd,
        String landLeaseholdGbn,
        String rgstDate,
        String roadNm,
        String roadNmBonbun,
        String roadNmBubun,
        String roadNmCd,
        String roadNmSeq,
        String roadNmSggCd,
        String roadNmbCd,
        String sggCd,
        String slerGbn,
        String umdCd,
        String umdNm,
        @JsonAnySetter @JsonAnyGetter Map<String, String> unknownFields
) {
}
