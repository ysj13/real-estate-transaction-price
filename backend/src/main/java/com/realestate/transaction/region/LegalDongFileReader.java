package com.realestate.transaction.region;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * 법정동 파일(국토교통부_전국 법정동, csv, UTF-8)을 읽는다.
 * 첫 줄이 칸 이름이고 칸은 쉼표로 나뉜다. 받은 파일에는 따옴표로 감싼 칸이 없어서 다루지 않고, 있으면 멈춘다.
 */
final class LegalDongFileReader {

    private static final String HEADER = "법정동코드,시도명,시군구명,읍면동명,리명,순번,생성일자";
    private static final int COLUMN_COUNT = 7;

    private LegalDongFileReader() {
    }

    /** 파일의 모든 줄. 빈 줄은 건너뛴다. 법정동 파일이 아니거나 읽을 수 없는 줄이 있으면 IllegalArgumentException. */
    static List<LegalDongRow> read(Path file) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // 파일 맨 앞의 바이트 순서 표시(BOM)는 칸 이름이 아니라서 뗀다
        if (lines.isEmpty() || !HEADER.equals(lines.get(0).replace("\uFEFF", "").strip())) {
            throw new IllegalArgumentException("법정동 파일이 아닙니다. 첫 줄이 \"" + HEADER + "\" 이어야 합니다: " + file);
        }
        List<LegalDongRow> rows = new ArrayList<>();
        for (int index = 1; index < lines.size(); index++) {
            String line = lines.get(index);
            if (!line.isBlank()) {
                rows.add(toRow(line, index + 1));
            }
        }
        return rows;
    }

    private static LegalDongRow toRow(String line, int lineNumber) {
        String[] cells = line.split(",", -1);
        if (line.contains("\"") || cells.length != COLUMN_COUNT) {
            throw new IllegalArgumentException("법정동 파일의 " + lineNumber + "번째 줄을 읽을 수 없습니다: " + line);
        }
        String code = cells[0].strip();
        String sidoName = clean(cells[1]);
        if (!code.matches("\\d{10}") || sidoName == null) {
            throw new IllegalArgumentException("법정동 파일의 " + lineNumber + "번째 줄에 법정동코드 10자리나 시도명이 없습니다: " + line);
        }
        try {
            String sequenceNumber = clean(cells[5]);
            String createdDate = clean(cells[6]);
            return new LegalDongRow(code.substring(0, 5), code.substring(5), sidoName, clean(cells[2]), clean(cells[3]), clean(cells[4]),
                    sequenceNumber == null ? null : Integer.valueOf(sequenceNumber),
                    createdDate == null ? null : LocalDate.parse(createdDate));
        } catch (NumberFormatException | DateTimeParseException e) {
            throw new IllegalArgumentException("법정동 파일의 " + lineNumber + "번째 줄의 순번이나 생성일자를 읽을 수 없습니다: " + line);
        }
    }

    /** 앞뒤 공백을 떼고, 비어 있으면 null 로 바꾼다. */
    private static String clean(String cell) {
        String stripped = cell.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
