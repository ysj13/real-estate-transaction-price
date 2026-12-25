package com.realestate.transaction.nearby;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

/**
 * 전국도시철도역사정보표준데이터 엑셀 파일(xlsx)을 읽는다. 첫 시트의 첫 줄이 칸 이름이다.
 * 칸은 자리가 아니라 이름으로 찾는다. 필요한 칸이 없으면 다른 파일로 보고 IllegalArgumentException 을 던진다.
 */
final class SubwayStationFileReader {

    private static final int COORDINATE_SCALE = 7;

    private SubwayStationFileReader() {
    }

    static List<SubwayStationRow> read(Path file) {
        try (Workbook workbook = WorkbookFactory.create(file.toFile(), null, true)) {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            Map<String, Integer> columns = new HashMap<>();
            Row header = sheet.getRow(sheet.getFirstRowNum());
            if (header != null) {
                header.forEach(cell -> columns.put(formatter.formatCellValue(cell).trim(), cell.getColumnIndex()));
            }
            List<SubwayStationRow> rows = new ArrayList<>();
            for (int index = sheet.getFirstRowNum() + 1; index <= sheet.getLastRowNum(); index++) {
                Row row = sheet.getRow(index);
                String stationName = row == null ? null : text(row, column(columns, "역사명"), formatter);
                // 이름이 없는 줄은 빈 줄이다
                if (stationName == null) {
                    continue;
                }
                rows.add(new SubwayStationRow(
                        text(row, column(columns, "역번호"), formatter), stationName,
                        text(row, column(columns, "노선번호"), formatter), text(row, column(columns, "노선명"), formatter),
                        text(row, column(columns, "환승역구분"), formatter),
                        coordinate(row, column(columns, "역위도"), formatter), coordinate(row, column(columns, "역경도"), formatter),
                        text(row, column(columns, "운영기관명"), formatter), text(row, column(columns, "역사도로명주소"), formatter),
                        date(row, column(columns, "데이터기준일자"), formatter)));
            }
            return rows;
        } catch (IOException e) {
            throw new IllegalArgumentException("지하철역 파일을 읽지 못했습니다: " + file, e);
        }
    }

    private static int column(Map<String, Integer> columns, String name) {
        Integer index = columns.get(name);
        if (index == null) {
            throw new IllegalArgumentException("지하철역 파일에 '" + name + "' 칸이 없습니다");
        }
        return index;
    }

    /** 칸의 글자. 비어 있으면 null. */
    private static String text(Row row, int column, DataFormatter formatter) {
        String value = formatter.formatCellValue(row.getCell(column)).trim();
        return value.isEmpty() ? null : value;
    }

    /** 날짜 칸. 엑셀 날짜로 적힌 줄은 2026-06-18 꼴로 바꾸고, 글자로 적힌 줄은 그대로 둔다. 비어 있으면 null. */
    private static String date(Row row, int column, DataFormatter formatter) {
        Cell cell = row.getCell(column);
        if (cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate().toString();
        }
        return text(row, column, formatter);
    }

    /** 좌표 칸. 숫자로 적힌 줄과 글자로 적힌 줄이 섞여 있어 둘 다 읽는다. 비어 있거나 수로 읽을 수 없으면 null. */
    private static BigDecimal coordinate(Row row, int column, DataFormatter formatter) {
        Cell cell = row.getCell(column);
        String value = cell == null ? "" : switch (cell.getCellType()) {
            case NUMERIC -> BigDecimal.valueOf(cell.getNumericCellValue()).toPlainString();
            default -> formatter.formatCellValue(cell).trim();
        };
        try {
            return value.isEmpty() ? null : new BigDecimal(value).setScale(COORDINATE_SCALE, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
