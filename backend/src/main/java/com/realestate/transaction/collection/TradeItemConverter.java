package com.realestate.transaction.collection;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 실거래가 응답 항목(문자열)을 서비스 테이블에 넣을 값으로 바꾼다. DB 를 쓰지 않아 테스트하기 쉽다.
 * 응답은 값이 없을 때 공백 한 칸을 보내므로, 앞뒤 공백을 떼고 비어 있으면 null 로 본다.
 * 꼭 있어야 하는 값이 없거나 읽을 수 없으면 조용히 넘기지 않고 예외를 낸다.
 */
public final class TradeItemConverter {

    /** 아파트 매매. building.housing_type, trade_source.housing_type, sale_transaction.housing_type 에 넣는다. */
    public static final String HOUSING_TYPE = "APT";

    /** 해제사유 발생일, 등기일자의 형식. 예: 25.02.03 */
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("yy.MM.dd");

    private TradeItemConverter() {
    }

    /** 처음 보는 단지 코드일 때 건물, 단지 코드, 주소를 만드는 데 쓰는 값. */
    public record BuildingSeed(
            String sourceSeq,
            String sourceName,
            Integer buildYear,
            String sigunguCode,
            String legalDongCode,
            String legalDongName,
            String jibun,
            String roadAddress,
            boolean landLeasehold,
            String roadKey,
            String roadName,
            String pnu
    ) {
    }

    /** 거래 1건. 어느 건물인지는 sourceSeq 로 찾는다. */
    public record SaleRow(
            String sourceSeq,
            LocalDate dealDate,
            int dealAmount,
            BigDecimal exclusiveArea,
            Integer floor,
            String dong,
            String dealType,
            boolean canceled,
            LocalDate canceledDate,
            LocalDate registeredDate,
            String sellerType,
            String buyerType,
            String agentSigunguName
    ) {
    }

    /**
     * @param requestedSigunguCode 수집할 때 요청한 시군구 코드. 항목에 sggCd 가 없을 때 대신 쓴다.
     */
    public static BuildingSeed toBuildingSeed(AptTradeItem item, String requestedSigunguCode) {
        String sourceSeq = required(item.aptSeq(), "aptSeq", item);
        String sigunguCode = orElse(clean(item.sggCd()), requestedSigunguCode);
        String legalDongCode = required(item.umdCd(), "umdCd", item);
        String jibun = clean(item.jibun());
        // 단지명이 비어 있는 항목이 있으면 지번으로 대신한다 (building.name 은 필수).
        String name = orElse(clean(item.aptNm()), orElse(jibun, sourceSeq));
        return new BuildingSeed(
                sourceSeq,
                name,
                toInteger(item.buildYear()),
                sigunguCode,
                legalDongCode,
                required(item.umdNm(), "umdNm", item),
                jibun,
                roadAddressOf(item),
                "Y".equalsIgnoreCase(clean(item.landLeaseholdGbn())),
                roadKeyOf(item),
                clean(item.roadNm()),
                pnuOf(sigunguCode, legalDongCode, item)
        );
    }

    public static SaleRow toSaleRow(AptTradeItem item) {
        String canceledType = clean(item.cdealType());
        return new SaleRow(
                required(item.aptSeq(), "aptSeq", item),
                LocalDate.of(
                        Integer.parseInt(required(item.dealYear(), "dealYear", item)),
                        Integer.parseInt(required(item.dealMonth(), "dealMonth", item)),
                        Integer.parseInt(required(item.dealDay(), "dealDay", item))),
                Integer.parseInt(required(item.dealAmount(), "dealAmount", item).replace(",", "")),
                toDecimal(item.excluUseAr()),
                toInteger(item.floor()),
                clean(item.aptDong()),
                clean(item.dealingGbn()),
                canceledType != null,
                toShortDate(item.cdealDay()),
                toShortDate(item.rgstDate()),
                clean(item.slerGbn()),
                clean(item.buyerGbn()),
                clean(item.estateAgentSggNm())
        );
    }

    /** 도로명 키: 도로명코드 12자리-지하 여부-건물 본번-건물 부번. 예: 116804166843-0-15-0. 재료가 하나라도 없으면 null. */
    static String roadKeyOf(AptTradeItem item) {
        String roadSigunguCode = clean(item.roadNmSggCd());
        String roadCode = clean(item.roadNmCd());
        Integer mainNumber = toInteger(item.roadNmBonbun());
        if (roadSigunguCode == null || roadCode == null || mainNumber == null) {
            return null;
        }
        return roadSigunguCode + roadCode
                + "-" + orElse(clean(item.roadNmbCd()), "0")
                + "-" + mainNumber
                + "-" + orZero(toInteger(item.roadNmBubun()));
    }

    /** 화면용 도로명 주소. 예: 삼성로135길 47, 개포로15길 32-8. 도로명이나 본번이 없으면 null. */
    static String roadAddressOf(AptTradeItem item) {
        String roadName = clean(item.roadNm());
        Integer mainNumber = toInteger(item.roadNmBonbun());
        if (roadName == null || mainNumber == null) {
            return null;
        }
        int subNumber = orZero(toInteger(item.roadNmBubun()));
        String underground = "1".equals(clean(item.roadNmbCd())) ? "지하 " : "";
        return roadName + " " + underground + mainNumber + (subNumber > 0 ? "-" + subNumber : "");
    }

    /** 필지 번호 19자리: 시군구 5 + 법정동 5 + 필지 구분 1 + 본번 4 + 부번 4. 재료가 하나라도 없으면 null. */
    static String pnuOf(String sigunguCode, String legalDongCode, AptTradeItem item) {
        String landCode = clean(item.landCd());
        Integer mainNumber = toInteger(item.bonbun());
        Integer subNumber = toInteger(item.bubun());
        if (sigunguCode == null || landCode == null || mainNumber == null || subNumber == null) {
            return null;
        }
        String pnu = sigunguCode + legalDongCode + landCode
                + String.format("%04d", mainNumber) + String.format("%04d", subNumber);
        return pnu.length() == 19 ? pnu : null;
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String required(String value, String fieldName, AptTradeItem item) {
        String cleaned = clean(value);
        if (cleaned == null) {
            throw new IllegalArgumentException("필수 값 " + fieldName + " 이 없습니다: aptSeq=" + item.aptSeq()
                    + ", aptNm=" + item.aptNm() + ", 계약일=" + item.dealYear() + "-" + item.dealMonth() + "-" + item.dealDay());
        }
        return cleaned;
    }

    private static String orElse(String value, String fallback) {
        return value != null ? value : fallback;
    }

    private static int orZero(Integer value) {
        return value != null ? value : 0;
    }

    private static Integer toInteger(String value) {
        String cleaned = clean(value);
        return cleaned == null ? null : Integer.valueOf(cleaned.replace(",", ""));
    }

    private static BigDecimal toDecimal(String value) {
        String cleaned = clean(value);
        return cleaned == null ? null : new BigDecimal(cleaned.replace(",", ""));
    }

    private static LocalDate toShortDate(String value) {
        String cleaned = clean(value);
        if (cleaned == null) {
            return null;
        }
        try {
            return LocalDate.parse(cleaned, SHORT_DATE);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("날짜를 읽지 못했습니다 (yy.MM.dd 가 아님): " + cleaned);
        }
    }
}
