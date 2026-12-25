package com.realestate.transaction.collection;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    /** 필지를 가리키는 지번: 본번, 본번-부번, 앞에 산이 붙은 것. 예: 144, 144-1, 산36-10 */
    private static final Pattern JIBUN = Pattern.compile("(산)?\\s*(\\d{1,4})(?:-(\\d{1,4}))?");
    private static final String LAND = "1";
    private static final String MOUNTAIN = "2";
    /** 계약 기간의 형식: 시작 연.월~끝 연.월. 한쪽이 비어 오기도 한다. 예: 24.11~26.11, ~27.04 */
    private static final Pattern CONTRACT_TERM = Pattern.compile("(\\d{2}\\.\\d{1,2})?\\s*~\\s*(\\d{2}\\.\\d{1,2})?");
    /** 계약갱신요구권을 썼을 때 오는 값 */
    private static final String RENEWAL_RIGHT_USED = "사용";

    /** 법정동 이름으로 법정동 코드를 찾는 방법. 변환이 DB 를 모르게 하려고 밖에서 받는다. */
    @FunctionalInterface
    interface LegalDongCodeFinder {

        /** 그 시군구에서 그 이름인 법정동의 코드 5자리. 없으면 null. */
        String codeOf(String sigunguCode, String legalDongName);
    }

    /** 필지 번호의 뒤 9자리 재료: 필지 구분 1 + 본번 4 + 부번 4. */
    private record Lot(String landCode, String mainNumber, String subNumber) {
    }

    private TradeItemConverter() {
    }

    /**
     * 매매 거래 1건. sale_transaction 한 줄이 된다.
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
     * 전세·월세 거래 1건. rent_transaction 한 줄이 된다.
     *
     * @param pnu                필지 번호 19자리. 건물을 찾는 데만 쓰고 저장하지 않는다. 만들 수 없으면 null
     * @param monthlyRent        월세 (만원). 0 이면 전세
     * @param contractStartMonth 계약 기간의 시작 월 (그 달 1일). 받은 값에 없으면 null
     * @param contractEndMonth   계약 기간의 끝 월 (그 달 1일). 받은 값에 없으면 null
     * @param contractType       계약 구분, 받은 그대로 (신규, 갱신)
     */
    record RentRow(
            String pnu,
            String legalDongName,
            String jibun,
            String complexName,
            LocalDate dealDate,
            int deposit,
            int monthlyRent,
            BigDecimal exclusiveArea,
            Integer floor,
            Integer buildYear,
            LocalDate contractStartMonth,
            LocalDate contractEndMonth,
            String contractType,
            boolean usedRenewalRight,
            Integer previousDeposit,
            Integer previousMonthlyRent
    ) {
    }

    /** 계약일. 연·월·일이 하나라도 없으면 예외. */
    static LocalDate dealDateOf(TradeItem item) {
        return LocalDate.of(
                Integer.parseInt(required(item.dealYear(), "dealYear", item)),
                Integer.parseInt(required(item.dealMonth(), "dealMonth", item)),
                Integer.parseInt(required(item.dealDay(), "dealDay", item)));
    }

    /** 매매 항목과 같은 방법으로 필지 번호를 만든다. 인자는 {@link #toSaleRow} 와 같다. */
    static RentRow toRentRow(TradeItem item, String requestedSigunguCode, LegalDongCodeFinder legalDongCodeFinder) {
        LocalDate[] contractMonths = contractMonthsOf(item.contractTerm());
        return new RentRow(
                pnuOf(item, requestedSigunguCode, legalDongCodeFinder),
                required(item.umdNm(), "umdNm", item),
                clean(item.jibun()),
                complexNameOf(item),
                dealDateOf(item),
                Integer.parseInt(required(item.deposit(), "deposit", item).replace(",", "")),
                Integer.parseInt(required(item.monthlyRent(), "monthlyRent", item).replace(",", "")),
                toDecimal(item.excluUseAr()),
                toInteger(item.floor()),
                toInteger(item.buildYear()),
                contractMonths[0],
                contractMonths[1],
                clean(item.contractType()),
                RENEWAL_RIGHT_USED.equals(clean(item.useRRRight())),
                toInteger(item.preDeposit()),
                toInteger(item.preMonthlyRent())
        );
    }

    /** 계약 기간을 {시작 월, 끝 월} 로 읽는다. 비어 있는 쪽은 null. 형식이 다르면 예외. */
    private static LocalDate[] contractMonthsOf(String contractTerm) {
        String cleaned = clean(contractTerm);
        if (cleaned == null) {
            return new LocalDate[] {null, null};
        }
        Matcher matcher = CONTRACT_TERM.matcher(cleaned);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("계약 기간을 읽지 못했습니다 (yy.MM~yy.MM 이 아님): " + cleaned);
        }
        return new LocalDate[] {monthOf(matcher.group(1)), monthOf(matcher.group(2))};
    }

    /** yy.MM 을 그 달 1일로. null 이면 null. */
    private static LocalDate monthOf(String yearMonth) {
        if (yearMonth == null) {
            return null;
        }
        String[] parts = yearMonth.split("\\.");
        return LocalDate.of(2000 + Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), 1);
    }

    /**
     * @param requestedSigunguCode 수집할 때 요청한 시군구 코드. 항목에 sggCd 가 없을 때 필지 번호를 만드는 데 대신 쓴다.
     * @param legalDongCodeFinder  항목에 법정동 코드가 없을 때 법정동 이름으로 코드를 찾는 방법
     */
    static SaleRow toSaleRow(TradeItem item, String requestedSigunguCode, LegalDongCodeFinder legalDongCodeFinder) {
        String canceledType = clean(item.cdealType());
        return new SaleRow(
                pnuOf(item, requestedSigunguCode, legalDongCodeFinder),
                required(item.umdNm(), "umdNm", item),
                clean(item.jibun()),
                complexNameOf(item),
                dealDateOf(item),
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
     * 시군구는 항목의 sggCd 를 쓰고 없으면 요청한 코드를 쓴다.
     * 법정동 코드와 필지 구분·본번·부번은 항목이 주면 그 값을 쓰고, 주지 않는 API 면 법정동 이름과 지번에서 읽는다.
     * 두 방법은 같은 필지 번호를 낸다 (둘 다 주는 아파트 원본 96만 건으로 확인).
     * 다음 경우에는 null 이다 (그 거래는 건물에 붙지 않는다).
     * <ul>
     *   <li>재료가 하나라도 없거나 다 붙인 것이 19자리가 아닐 때</li>
     *   <li>필지 구분이 대지·산이 아니거나 본번이 0000 일 때. 필지를 가리키지 못하는 값이라 필지 번호를 만들지 않는다.
     *       건축물대장 쪽(RegisterSourceRows.pnuOf)과 같은 규칙이다.</li>
     * </ul>
     */
    static String pnuOf(TradeItem item, String requestedSigunguCode, LegalDongCodeFinder legalDongCodeFinder) {
        String sigunguCode = orElse(clean(item.sggCd()), requestedSigunguCode);
        String legalDongCode = legalDongCodeOf(item, sigunguCode, legalDongCodeFinder);
        Lot lot = lotOf(item);
        if (sigunguCode == null || legalDongCode == null || lot == null) {
            return null;
        }
        if (!PARCEL_LAND_CODES.contains(lot.landCode()) || lot.mainNumber().equals(NO_MAIN_NUMBER)) {
            return null;
        }
        String pnu = sigunguCode + legalDongCode + lot.landCode() + lot.mainNumber() + lot.subNumber();
        return pnu.length() == 19 ? pnu : null;
    }

    private static String legalDongCodeOf(TradeItem item, String sigunguCode, LegalDongCodeFinder legalDongCodeFinder) {
        String code = clean(item.umdCd());
        String name = clean(item.umdNm());
        if (code != null || sigunguCode == null || name == null) {
            return code;
        }
        return legalDongCodeFinder.codeOf(sigunguCode, name);
    }

    /** 필지 구분·본번·부번. 항목에 셋 다 없으면 지번에서 읽는다. 재료가 모자라거나 지번이 필지를 가리키지 않으면 null. */
    private static Lot lotOf(TradeItem item) {
        String landCode = clean(item.landCd());
        String mainNumber = clean(item.bonbun());
        String subNumber = clean(item.bubun());
        if (landCode == null && mainNumber == null && subNumber == null) {
            return lotOfJibun(clean(item.jibun()));
        }
        String main = fourDigits(mainNumber);
        String sub = fourDigits(subNumber);
        return landCode == null || main == null || sub == null ? null : new Lot(landCode, main, sub);
    }

    private static Lot lotOfJibun(String jibun) {
        Matcher matcher = jibun == null ? null : JIBUN.matcher(jibun);
        if (matcher == null || !matcher.matches()) {
            return null;
        }
        String subNumber = matcher.group(3) == null ? "0" : matcher.group(3);
        return new Lot(matcher.group(1) == null ? LAND : MOUNTAIN, fourDigits(matcher.group(2)), fourDigits(subNumber));
    }

    /** 단지명. API 마다 필드 이름이 다르고 한 항목에는 하나만 온다. */
    static String complexNameOf(TradeItem item) {
        return orElse(clean(item.aptNm()), orElse(clean(item.offiNm()), clean(item.mhouseNm())));
    }

    /** 본번·부번을 앞을 0 으로 채운 네 자리로 맞춘다. 비었거나 숫자가 아니면 null. */
    private static String fourDigits(String cleaned) {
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

    private static String required(String value, String fieldName, TradeItem item) {
        String cleaned = clean(value);
        if (cleaned == null) {
            throw new IllegalArgumentException("필수 값 " + fieldName + " 이 없습니다: 단지명=" + complexNameOf(item)
                    + ", 지번=" + item.jibun() + ", 계약일=" + item.dealYear() + "-" + item.dealMonth() + "-" + item.dealDay());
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
