package com.realestate.transaction.nearby;

import java.math.BigDecimal;

/** 지하철역 파일의 한 줄. 칸 이름은 subway_station 테이블과 같다. 파일에 비어 있는 칸은 null. */
record SubwayStationRow(String stationNumber, String stationName, String lineNumber, String lineName, String transferType,
                        BigDecimal latitude, BigDecimal longitude, String operatorName, String roadAddress, String baseDate) {
}
