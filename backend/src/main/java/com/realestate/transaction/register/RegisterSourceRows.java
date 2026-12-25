package com.realestate.transaction.register;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 건축물대장 파일의 한 줄을 register_* 테이블의 칸 순서대로 글자 배열로 바꾼다.
 * 값은 받은 그대로 두되, 숫자·날짜 칸은 DB 가 읽을 수 있는 글자만 남기고 나머지는 null 로 둔다.
 * 열 순서는 건축HUB 건축물대장 API 의 응답 항목 순서와 같다 (2026년 11월분 파일로 API 응답과 대조해 확인).
 * 폐쇄말소대장의 전유공용면적 파일은 관리번호 뒤에 칸이 셋 더 있을 뿐 나머지 순서가 같아서, 그 칸을 뺀 뒤 같은 방법으로 바꾼다.
 */
final class RegisterSourceRows {

    static final String RECAP_TITLE_COLUMNS = """
            register_key, sigungu_code, legal_dong_code, land_type, bun, ji, pnu, lot_address, road_address, building_name,
            special_lot_name, block_name, lot_name, other_lot_count, land_area, building_area, building_coverage_ratio,
            total_floor_area, floor_area_for_ratio, floor_area_ratio, main_purpose_code, main_purpose_name,
            other_purpose, household_count, family_count, unit_count, main_building_count, attached_building_count,
            attached_building_area, parking_count, permit_date, construction_start_date, approved_date, created_date""";

    static final String TITLE_COLUMNS = """
            register_key, is_collective, sigungu_code, legal_dong_code, land_type, bun, ji, pnu, lot_address, road_address,
            building_name, special_lot_name, block_name, lot_name, other_lot_count, dong_name, is_main_building, land_area,
            building_area, building_coverage_ratio, total_floor_area, floor_area_for_ratio, floor_area_ratio,
            structure_code, structure_name, main_purpose_code, main_purpose_name, other_purpose, household_count,
            family_count, unit_count, height, ground_floor_count, underground_floor_count, passenger_elevator_count,
            emergency_elevator_count, parking_count, permit_date, construction_start_date, approved_date, created_date""";

    static final String UNIT_COLUMNS =
            "sigungu_code, pnu, dong_name, ho_name, is_exclusive, purpose_code, purpose_name, area, closed_date";

    static final String ATTACHED_PARCEL_COLUMNS = "register_key, sigungu_code, pnu, attached_pnu";

    private static final int RECAP_TITLE_FILE_COLUMNS = 64;
    private static final int TITLE_FILE_COLUMNS = 77;
    private static final int UNIT_FILE_COLUMNS = 39;
    private static final int ATTACHED_FILE_COLUMNS = 33;

    /** 면적 칸(NUMERIC(14,4))에 들어가는 가장 큰 값 */
    private static final BigDecimal MAX_AREA = new BigDecimal("9999999999");
    /** 비율 칸(NUMERIC(12,4))과 높이 칸에 들어가는 가장 큰 값 */
    private static final BigDecimal MAX_RATIO = new BigDecimal("9999999");
    /** 호 하나의 면적으로 받아들이는 가장 큰 값 ㎡ */
    private static final double MAX_UNIT_AREA = 9_999_999;

    private static final Pattern RESIDENTIAL_COMMON =
            Pattern.compile("계단|복도|벽체|외벽|홀|승강기|엘리베이터|코아|코어|elev|e/v");
    private static final Pattern OTHER_COMMON = Pattern.compile("주차|지하|기계|전기|관리|경비|창고|대피");

    /** 폐쇄말소대장 파일에서 관리번호 바로 뒤에 더 있는 칸의 수 (폐쇄말소 구분 코드, 구분 이름, 폐쇄말소일) */
    static final int CLOSED_COLUMNS = 3;
    /** 건물이나 그 일부가 없어져 대장에서 지워진 줄의 구분 코드. 말소, 일부말소 */
    private static final Set<String> REMOVED_CODES = Set.of("2", "6");

    private RegisterSourceRows() {
    }

    /**
     * 총괄표제부 한 줄. 열 수가 모자라거나 관리번호·시군구·법정동이 없으면 null.
     * 필지를 가리키지 못하는 줄은 필지 번호만 비운다.
     */
    static String[] recapTitle(String[] c) {
        if (c.length < RECAP_TITLE_FILE_COLUMNS || !hasKeys(c[0], c[10], c[11])) {
            return null;
        }
        return new String[] {
                c[0].strip(), c[10], c[11], oneChar(c[12]), fourChars(c[13]), fourChars(c[14]),
                pnuOf(c[10], c[11], c[12], c[13], c[14]),
                text(c[7], 300), text(c[8], 300), text(c[9], 200), text(c[15], 200), text(c[16], 50), text(c[17], 50),
                integer(c[18]),
                number(c[24], MAX_AREA), number(c[25], MAX_AREA), number(c[26], MAX_RATIO), number(c[27], MAX_AREA),
                number(c[28], MAX_AREA), number(c[29], MAX_RATIO),
                text(c[30], 5), text(c[31], 100), text(c[32], 500),
                integer(c[33]), integer(c[34]), integer(c[55]), integer(c[35]), integer(c[36]), number(c[37], MAX_AREA),
                integer(c[38]), date(c[47]), date(c[48]), date(c[49]), date(c[63])
        };
    }

    /**
     * 표제부 한 줄. 열 수가 모자라거나 관리번호·시군구·법정동이 없으면 null.
     * 필지를 가리키지 못하는 줄은 필지 번호만 비운다.
     */
    static String[] title(String[] c) {
        if (c.length < TITLE_FILE_COLUMNS || !hasKeys(c[0], c[8], c[9])) {
            return null;
        }
        int parking = count(c[50]) + count(c[52]) + count(c[54]) + count(c[56]);
        return new String[] {
                c[0].strip(), bool(c[1].equals("2")), c[8], c[9], oneChar(c[10]), fourChars(c[11]), fourChars(c[12]),
                pnuOf(c[8], c[9], c[10], c[11], c[12]),
                text(c[5], 300), text(c[6], 300), text(c[7], 200), text(c[13], 200), text(c[14], 50), text(c[15], 50),
                integer(c[16]),
                cut(c[22].strip(), 200), c[23].equals("0") ? "t" : c[23].equals("1") ? "f" : null,
                number(c[25], MAX_AREA), number(c[26], MAX_AREA), number(c[27], MAX_RATIO), number(c[28], MAX_AREA),
                number(c[29], MAX_AREA), number(c[30], MAX_RATIO),
                text(c[31], 5), text(c[32], 100), text(c[34], 5), text(c[35], 100), text(c[36], 500),
                integer(c[40]), integer(c[41]), integer(c[66]), number(c[42], MAX_RATIO), integer(c[43]), integer(c[44]),
                integer(c[45]), integer(c[46]), Integer.toString(parking),
                date(c[58]), date(c[59]), date(c[60]), date(c[74])
        };
    }

    /**
     * 폐쇄말소대장의 전유공용면적 한 줄. 말소된 줄(말소, 일부말소)만 말소일과 함께 돌려준다.
     * 대장을 합치거나 옮기느라 닫은 줄(폐쇄, 일부폐쇄)은 건물이 없어진 것이 아니라서 null 이다. 말소일을 읽을 수 없어도 null.
     */
    static String[] closedUnit(String[] c) {
        if (c.length <= CLOSED_COLUMNS || !REMOVED_CODES.contains(c[1])) {
            return null;
        }
        String closedDate = date(c[3]);
        String[] current = new String[c.length - CLOSED_COLUMNS];
        current[0] = c[0];
        System.arraycopy(c, 1 + CLOSED_COLUMNS, current, 1, current.length - 1);
        String[] row = unit(current);
        if (closedDate == null || row == null) {
            return null;
        }
        row[row.length - 1] = closedDate;
        return row;
    }

    /**
     * 전유공용면적 한 줄. 전유 줄은 모두, 공용 줄은 공급면적에 드는 주거공용(지상의 계단·복도 등)만 돌려준다.
     * 그 밖의 줄이나 읽을 수 없는 줄은 null. 맨 뒤의 말소일은 비워 둔다 (지금 대장의 줄).
     */
    static String[] unit(String[] c) {
        if (c.length < UNIT_FILE_COLUMNS) {
            return null;
        }
        boolean exclusive = c[26].equals("1");
        if (!exclusive && !(c[26].equals("2") && isResidentialCommon(c[24], c[36]))) {
            return null;
        }
        String pnu = pnuOf(c[8], c[9], c[10], c[11], c[12]);
        double area;
        try {
            area = Double.parseDouble(c[37].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        if (pnu == null || !(area > 0) || area > MAX_UNIT_AREA) {
            return null;
        }
        return new String[] {
                c[8], pnu, cut(c[21].strip(), 200), cut(c[22].strip(), 200), bool(exclusive),
                cut(c[34].strip(), 5), cut(c[35].strip(), 100), c[37].trim(), null
        };
    }

    /** 부속지번 한 줄. 대표 지번이나 부속지번이 필지를 가리키지 못하거나 둘이 같으면 null. */
    static String[] attachedParcel(String[] c) {
        if (c.length < ATTACHED_FILE_COLUMNS || c[0].isBlank()) {
            return null;
        }
        String pnu = pnuOf(c[8], c[9], c[10], c[11], c[12]);
        String attached = pnuOf(c[23], c[24], c[25], c[26], c[27]);
        if (pnu == null || attached == null || pnu.equals(attached)) {
            return null;
        }
        return new String[] {c[0].strip(), c[8], pnu, attached};
    }

    /**
     * 시군구 코드 5자리, 법정동 코드 5자리, 대지 구분(0 대지, 1 산), 번 4자리, 지 4자리로 필지 번호(PNU) 19자리를 만든다.
     * 필지 번호의 11번째 자리는 대지 구분에 1을 더한 값이다.
     * 대지 구분이 대지·산이 아니거나 번이 0000 이면 필지를 가리키지 못하므로 null 이다.
     * 블록 대지(대지 구분 2)가 그렇다. 번·지가 0000 이라 한 법정동의 여러 단지가 같은 값이 된다.
     * 실거래의 TradeItemConverter.pnuOf 와 같은 규칙이다. 모양이 맞지 않아도 null.
     */
    static String pnuOf(String sigunguCode, String legalDongCode, String landType, String bun, String ji) {
        if (sigunguCode.length() != 5 || legalDongCode.length() != 5 || bun.length() != 4 || ji.length() != 4
                || !(landType.equals("0") || landType.equals("1")) || bun.equals("0000")) {
            return null;
        }
        return sigunguCode + legalDongCode + (char) (landType.charAt(0) + 1) + bun + ji;
    }

    /**
     * 공급면적에 드는 공용 부분인지. 대장에 주거공용·기타공용 구분이 없어서 층 구분과 용도 글자로 가린다.
     * 지하에 있거나 주차장·기계실·관리실처럼 단지 전체가 쓰는 곳은 뺀다.
     *
     * @param floorType 층 구분 이름. 지상, 지하 등
     * @param use       그 부분의 용도를 적은 글
     */
    static boolean isResidentialCommon(String floorType, String use) {
        String text = use.toLowerCase(Locale.ROOT);
        return !floorType.contains("지하")
                && RESIDENTIAL_COMMON.matcher(text).find()
                && !OTHER_COMMON.matcher(text).find();
    }

    private static boolean hasKeys(String registerKey, String sigunguCode, String legalDongCode) {
        return !registerKey.isBlank() && registerKey.strip().length() <= 40
                && sigunguCode.length() == 5 && legalDongCode.length() == 5;
    }

    /** 비어 있으면 null, 길면 자른다. */
    private static String text(String value, int maxLength) {
        String text = value.strip();
        return text.isEmpty() ? null : cut(text, maxLength);
    }

    private static String cut(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static String oneChar(String value) {
        return value.length() == 1 ? value : null;
    }

    private static String fourChars(String value) {
        return value.length() == 4 ? value : null;
    }

    private static String bool(boolean value) {
        return value ? "t" : "f";
    }

    /** 숫자. 비어 있거나 숫자가 아니거나 칸에 안 들어가게 크면 null. */
    private static String number(String value, BigDecimal max) {
        BigDecimal number = decimal(value);
        return number == null || number.abs().compareTo(max) > 0 ? null : number.toPlainString();
    }

    /** 칸에 그대로 넣는 개수. 비어 있거나 숫자가 아니거나 int 에 안 들어가면 null. */
    private static String integer(String value) {
        BigDecimal number = decimal(value);
        if (number == null || number.abs().compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
            return null;
        }
        return Integer.toString(number.intValue());
    }

    /** 더해서 쓰는 개수(주차대수). {@link #integer} 와 달리 비어 있거나 숫자가 아니면 0 이다. */
    static int count(String value) {
        BigDecimal number = decimal(value);
        return number == null ? 0 : number.intValue();
    }

    private static BigDecimal decimal(String value) {
        String text = value.strip();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** yyyyMMdd 를 yyyy-MM-dd 로 바꾼다. 8자리 숫자가 아니거나 없는 날짜면 null. */
    static String date(String value) {
        String text = value.strip();
        if (text.length() != 8 || !text.chars().allMatch(Character::isDigit)) {
            return null;
        }
        // 00000803 처럼 연도가 말이 안 되는 값이 있다. DB 의 날짜 칸이 받지 못한다
        int year = Integer.parseInt(text, 0, 4, 10);
        if (year < 1000) {
            return null;
        }
        try {
            return LocalDate.of(year, Integer.parseInt(text, 4, 6, 10), Integer.parseInt(text, 6, 8, 10)).toString();
        } catch (DateTimeException e) {
            return null;
        }
    }
}
