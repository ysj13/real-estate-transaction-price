package com.realestate.transaction.roadaddress;

/**
 * 건물DB 의 한 줄에서 쓰는 칸. 빈 칸은 null 이다.
 *
 * @param pnu 필지 번호. 법정동코드 + 산여부(0 이면 1, 1 이면 2) + 지번본번 네 자리 + 지번부번 네 자리
 */
record RoadAddressBuildingRow(String buildingManagementNumber, String pnu, String registerBuildingName, String detailBuildingName,
                              String sigunguBuildingName, boolean apartmentHouse) {

    /** 받은 줄의 칸 순서: 0 법정동코드, 5 산여부, 6 지번본번, 7 지번부번, 13 건축물대장 건물명, 14 상세건물명, 15 건물관리번호, 25 시군구용 건물명, 26 공동주택여부. */
    static RoadAddressBuildingRow of(String[] columns) {
        String pnu = columns[0] + ("1".equals(columns[5]) ? "2" : "1") + pad(columns[6]) + pad(columns[7]);
        return new RoadAddressBuildingRow(columns[15], pnu, blankToNull(columns[13]), blankToNull(columns[14]), blankToNull(columns[25]),
                "1".equals(columns[26]));
    }

    String sigunguCode() {
        return pnu.substring(0, 5);
    }

    private static String pad(String number) {
        return "0".repeat(Math.max(0, 4 - number.length())) + number;
    }

    private static String blankToNull(String value) {
        return value.isBlank() ? null : value.strip();
    }
}
