package com.realestate.transaction.register;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;

/**
 * 건축물대장 파일의 한 줄에서 쓰는 열만 뽑은 값.
 * 열 순서는 건축HUB 건축물대장 API 의 응답 항목 순서와 같다 (2026년 11월분 파일로 API 응답과 대조해 확인).
 */
final class RegisterRows {

    private RegisterRows() {
    }

    /**
     * 총괄표제부 한 줄. 단지 전체의 값이다.
     *
     * @param pnu            대지의 PNU 19자리
     * @param householdCount 세대수 (hhldCnt)
     * @param mainBuildings  주건축물 수 (mainBldCnt)
     * @param parkingCount   총 주차대수 (totPkngCnt)
     * @param coverageRatio  건폐율 % (bcRat)
     * @param floorAreaRatio 용적률 % (vlRat)
     * @param approvedDate   사용승인일 (useAprDay). 없거나 날짜가 아니면 null
     */
    record Recap(String pnu, int householdCount, int mainBuildings, int parkingCount,
                 BigDecimal coverageRatio, BigDecimal floorAreaRatio, LocalDate approvedDate) {

        private static final int COLUMNS = 64;

        /** 열 수가 모자라거나 대지 구분이 숫자가 아니면 null. */
        static Recap parse(String[] c) {
            String pnu = c.length < COLUMNS ? null : pnuOf(c[10], c[11], c[12], c[13], c[14]);
            if (pnu == null) {
                return null;
            }
            return new Recap(pnu, count(c[33]), count(c[35]), count(c[38]),
                    ratio(c[26]), ratio(c[29]), date(c[49]));
        }
    }

    /**
     * 표제부 한 줄. 동 하나(또는 부속 건물 하나)의 값이다.
     *
     * @param pnu            대지의 PNU 19자리
     * @param dongName       동 이름 (dongNm). 없으면 빈 문자열
     * @param householdCount 그 동의 세대수 (hhldCnt)
     * @param parkingCount   옥내·옥외, 기계식·자주식 주차대수의 합
     * @param coverageRatio  건폐율 % (bcRat)
     * @param floorAreaRatio 용적률 % (vlRat)
     * @param approvedDate   사용승인일 (useAprDay). 없거나 날짜가 아니면 null
     */
    record Title(String pnu, String dongName, int householdCount, int parkingCount,
                 BigDecimal coverageRatio, BigDecimal floorAreaRatio, LocalDate approvedDate) {

        private static final int COLUMNS = 77;

        /** 열 수가 모자라거나 대지 구분이 숫자가 아니면 null. */
        static Title parse(String[] c) {
            String pnu = c.length < COLUMNS ? null : pnuOf(c[8], c[9], c[10], c[11], c[12]);
            if (pnu == null) {
                return null;
            }
            int parking = count(c[50]) + count(c[52]) + count(c[54]) + count(c[56]);
            return new Title(pnu, c[22].strip(), count(c[40]), parking, ratio(c[27]), ratio(c[30]), date(c[60]));
        }
    }

    /**
     * 시군구 코드 5자리, 법정동 코드 5자리, 대지 구분(0 대지, 1 산, 2 블록), 번 4자리, 지 4자리로 PNU 를 만든다.
     * PNU 의 11번째 자리는 대지 구분에 1을 더한 값이다. 모양이 맞지 않으면 null.
     */
    static String pnuOf(String sigunguCode, String legalDongCode, String landType, String bun, String ji) {
        if (sigunguCode.length() != 5 || legalDongCode.length() != 5 || landType.length() != 1
                || !Character.isDigit(landType.charAt(0)) || bun.length() != 4 || ji.length() != 4) {
            return null;
        }
        return sigunguCode + legalDongCode + (char) (landType.charAt(0) + 1) + bun + ji;
    }

    /** 개수. 비어 있거나 숫자가 아니면 0. */
    static int count(String text) {
        BigDecimal value = number(text);
        return value == null ? 0 : value.intValue();
    }

    /** 비율(%). 비어 있거나 0 이하이거나 DB 자리수(99999.99)를 넘으면 null. */
    static BigDecimal ratio(String text) {
        BigDecimal value = number(text);
        if (value == null || value.signum() <= 0 || value.compareTo(new BigDecimal("99999.99")) > 0) {
            return null;
        }
        return value;
    }

    /** yyyyMMdd. 비어 있거나 없는 날짜면 null. */
    static LocalDate date(String text) {
        String value = text.strip();
        if (value.length() != 8 || !value.chars().allMatch(Character::isDigit)) {
            return null;
        }
        try {
            return LocalDate.of(Integer.parseInt(value, 0, 4, 10), Integer.parseInt(value, 4, 6, 10),
                    Integer.parseInt(value, 6, 8, 10));
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static BigDecimal number(String text) {
        String value = text.strip();
        if (value.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
