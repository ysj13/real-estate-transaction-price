package com.realestate.transaction.collection;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Set;

/**
 * 실거래가 응답 항목(문자열)을 서비스 테이블에 넣을 값으로 바꾼다. DB 를 쓰지 않아 테스트하기 쉽다.
 * 응답은 값이 없을 때 공백 한 칸을 보내므로, 앞뒤 공백을 떼고 비어 있으면 null 로 본다.
 * 꼭 있어야 하는 값이 없거나 읽을 수 없으면 조용히 넘기지 않고 예외를 낸다.
 */
final class TradeItemConverter {

    /** 해제사유 발생일, 등기일자의 형식. 예: 25.02.03 */
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("yy.MM.dd");
    /** 필지를 가리키는 필지 구분(landCd): 1 대지, 2 산 */
    private static final Set<String> PARCEL_LAND_CODES = Set.of("1", "2");
    /** 본번이 없을 때 자리만 채워 오는 값 */
    private static final String NO_MAIN_NUMBER = "0000";

    private TradeItemConverter() {
    }

    /**
     * 거래 1건. sale_transaction 한 줄이 된다.
     *
     * @param pnu           필지 번호 19자리. 건물을 찾는 데만 쓰고 저장하지 않는다. 만들 수 없으면 null
     * @param legalDongName 법정동 이름, 받은 그대로
     * @param jibun         지번, 받은 그대로
     * @param complexName   단지명, 받은 그대로
     */
    record SaleRow(
            String pnu,
            String legalDongName,
            String jibun,
            String complexName,
            LocalDate dealDate,
            int dealAmount,
            BigDecimal exclusiveArea,
            String dong,
            Integer floor,
            Integer buildYear,
            String dealType,
            boolean canceled,
            LocalDate canceledDate,
            LocalDate registeredDate
    ) {
    }

    /**
     * @param requestedSigunguCode 수집할 때 요청한 시군구 코드. 항목에 sggCd 가 없을 때 필지 번호를 만드는 데 대신 쓴다.
     */
    static SaleRow toSaleRow(AptTradeItem item, String requestedSigunguCode) {
        String canceledType = clean(item.cdealType());
        return new SaleRow(
                pnuOf(item, requestedSigunguCode),
                required(item.umdNm(), "umdNm", item),
                clean(item.jibun()),
                clean(item.aptNm()),
                LocalDate.of(
                        Integer.parseInt(required(item.dealYear(), "dealYear", item)),
                        Integer.parseInt(required(item.dealMonth(), "dealMonth", item)),
                        Integer.parseInt(required(item.dealDay(), "dealDay", item))),
                Integer.parseInt(required(item.dealAmount(), "dealAmount", item).replace(",", "")),
                toDecimal(item.excluUseAr()),
                clean(item.aptDong()),
                toInteger(item.floor()),
                toInteger(item.buildYear()),
                clean(item.dealingGbn()),
                canceledType != null,
                toShortDate(item.cdealDay()),
                toShortDate(item.rgstDate())
        );
    }

    /**
     * 필지 번호 19자리: 시군구 5 + 법정동 5 + 필지 구분 1 + 본번 4 + 부번 4.
     * 시군구는 항목의 sggCd 를 쓰고 없으면 요청한 코드를 쓴다. 필지 구분은 받은 그대로 넣는다.
     * 다음 경우에는 null 이다 (그 거래는 건물에 붙지 않는다).
     * <ul>
     *   <li>재료가 하나라도 없거나 다 붙인 것이 19자리가 아닐 때</li>
     *   <li>필지 구분이 대지·산이 아니거나 본번이 0000 일 때. 필지를 가리키지 못하는 값이라 필지 번호를 만들지 않는다.
     *       건축물대장 쪽(RegisterSourceRows.pnuOf)과 같은 규칙이다.</li>
     * </ul>
     */
    static String pnuOf(AptTradeItem item, String requestedSigunguCode) {
        String sigunguCode = orElse(clean(item.sggCd()), requestedSigunguCode);
        String legalDongCode = clean(item.umdCd());
        String landCode = clean(item.landCd());
        String mainNumber = fourDigits(item.bonbun());
        String subNumber = fourDigits(item.bubun());
        if (sigunguCode == null || legalDongCode == null || landCode == null || mainNumber == null || subNumber == null) {
            return null;
        }
        if (!PARCEL_LAND_CODES.contains(landCode) || mainNumber.equals(NO_MAIN_NUMBER)) {
            return null;
        }
        String pnu = sigunguCode + legalDongCode + landCode + mainNumber + subNumber;
        return pnu.length() == 19 ? pnu : null;
    }

    /** 본번·부번을 앞을 0 으로 채운 네 자리로 맞춘다. 비었거나 숫자가 아니면 null. */
    private static String fourDigits(String value) {
        String cleaned = clean(value);
        if (cleaned == null || !cleaned.matches("\\d{1,9}")) {
            return null;
        }
        return String.format("%04d", Integer.parseInt(cleaned));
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
