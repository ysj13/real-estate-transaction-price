package com.realestate.transaction.kapt;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * K-apt 자료실(k-apt.go.kr 소통마당 &gt; 자료실 &gt; 기본정보)에 매주 올라오는 "단지 기본정보" 엑셀 파일을 kapt_complex 에 넣는다.
 * <p>
 * 파일 하나에 전국 단지가 다 들어 있어서 단지마다 API 를 부르지 않아도 된다.
 * 파일에는 법정동 코드가 없어서, 목록 API({@link KaptRunner})로 이미 받아 둔 단지(kapt_code 가 같은 줄)만 채운다.
 * 여러 번 넣어도 결과가 같다. building 은 고치지 않는다.
 * <p>
 * 파일의 세대수는 대장 세대수가 있는 단지 894개 중 818개(91%)가 대장과 같았다 (2026-12-22, 2026-12-18 파일로 확인).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KaptFileLoader {

    private static final String SHEET = "xl/worksheets/sheet1.xml";
    private static final Pattern JIBUN = Pattern.compile("^(산)?\\d+(-\\d*)?$");
    private static final Pattern FILE_DATE = Pattern.compile("^(\\d{8})");
    private static final DateTimeFormatter BASIC_DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final int BATCH_SIZE = 1000;
    private static final int MAX_ADDRESS = 200;
    private static final int MAX_JIBUN = 20;

    private static final String CODE = "단지코드";
    private static final String ADDRESS = "법정동주소";
    private static final String ROAD_ADDRESS = "도로명주소";
    private static final String APPROVED_DATE = "사용승인일";
    private static final String DONGS = "동수";
    private static final String HOUSEHOLDS = "세대수";
    private static final String PARKING = "총주차대수";
    private static final List<String> REQUIRED =
            List.of(CODE, ADDRESS, ROAD_ADDRESS, APPROVED_DATE, DONGS, HOUSEHOLDS, PARKING);

    private final JdbcTemplate jdbcTemplate;

    /**
     * @param rows      파일의 단지 수
     * @param updated   채운 단지 수
     * @param notInList 목록 API 로 받아 둔 단지에 없어서 넣지 않은 단지 수 (다른 지역이거나 목록에 없는 단지)
     * @param fileDate  파일을 뽑은 날. 파일 이름에서 알 수 없으면 null
     */
    public record Result(int rows, int updated, int notInList, LocalDate fileDate) {
    }

    record Row(String kaptCode, String address, String roadAddress, LocalDate approvedDate, Integer dongCount,
               Integer householdCount, Integer parkingCount) {
    }

    /** @throws IllegalArgumentException 파일이 없거나 필요한 열이 없을 때 */
    @Transactional
    public Result load(Path file) {
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("파일이 없습니다: " + file);
        }
        LocalDate fileDate = fileDateOf(file.getFileName().toString());
        Date sqlFileDate = fileDate == null ? null : Date.valueOf(fileDate);
        int[] counts = new int[2];
        List<Object[]> batch = new ArrayList<>();
        Consumer<Row> onRow = row -> {
            counts[0]++;
            String jibun = jibunOf(row.address());
            batch.add(new Object[] {cut(row.address()), jibun != null && jibun.length() > MAX_JIBUN ? null : jibun,
                    cut(row.roadAddress()),
                    row.householdCount(), row.dongCount(),
                    row.approvedDate() == null ? null : Date.valueOf(row.approvedDate()), row.parkingCount(),
                    sqlFileDate, row.kaptCode()});
            if (batch.size() >= BATCH_SIZE) {
                counts[1] += flush(batch);
            }
        };
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry entry = zip.getEntry(SHEET);
            if (entry == null) {
                throw new IllegalArgumentException("엑셀 파일(xlsx)이 아닙니다: " + file);
            }
            try (InputStream in = zip.getInputStream(entry)) {
                read(in, onRow);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("K-apt 파일을 읽지 못했습니다: " + file, e);
        }
        counts[1] += flush(batch);
        Result result = new Result(counts[0], counts[1], counts[0] - counts[1], fileDate);
        log.info("K-apt 파일 적재: {}", result);
        return result;
    }

    /**
     * 지번 주소에서 지번을 뽑는다. 주소는 "서울특별시 강남구 개포동 660-4 단지명" 꼴이고, 부번 없이 "1279-" 로 끝나기도 한다.
     *
     * @return 지번. 예: 660-4, 1279, 산12-3. 찾지 못하면 null
     */
    static String jibunOf(String address) {
        if (address == null) {
            return null;
        }
        String[] tokens = address.strip().split("\\s+");
        // 맨 앞(시도)은 지번일 수 없다. 단지명이 숫자로 시작해도 지번이 먼저 나온다.
        for (int i = 1; i < tokens.length; i++) {
            if (JIBUN.matcher(tokens[i]).matches()) {
                String jibun = tokens[i].endsWith("-") ? tokens[i].substring(0, tokens[i].length() - 1) : tokens[i];
                return jibun.endsWith("-0") ? jibun.substring(0, jibun.length() - 2) : jibun;
            }
        }
        return null;
    }

    /** 주소 칸에 여러 필지를 길게 적어 둔 단지가 있어서, 칸 길이에 맞춰 자른다. */
    private static String cut(String value) {
        return value == null || value.length() <= MAX_ADDRESS ? value : value.substring(0, MAX_ADDRESS);
    }

    private int flush(List<Object[]> batch) {
        if (batch.isEmpty()) {
            return 0;
        }
        int[] updated = jdbcTemplate.batchUpdate("""
                update kapt_complex
                set address = ?, jibun = ?, road_address = ?,
                    household_count = ?, dong_count = ?, approved_date = ?, parking_count = ?, file_date = ?
                where kapt_code = ?
                """, batch);
        batch.clear();
        int sum = 0;
        for (int count : updated) {
            sum += Math.max(count, 0);
        }
        return sum;
    }

    /**
     * 시트를 한 줄씩 읽는다. "단지코드"가 있는 줄을 머리말로 보고, 그 아래 줄을 단지로 넘긴다.
     * 열은 위치가 아니라 머리말 이름으로 찾는다.
     */
    static void read(InputStream sheet, Consumer<Row> onRow) {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        Map<String, Integer> columns = null;
        try {
            XMLStreamReader reader = factory.createXMLStreamReader(sheet);
            Map<Integer, String> cells = new HashMap<>();
            int column = -1;
            StringBuilder text = null;
            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    String name = reader.getLocalName();
                    if (name.equals("row")) {
                        cells.clear();
                        column = -1;
                    } else if (name.equals("c")) {
                        if ("s".equals(reader.getAttributeValue(null, "t"))) {
                            throw new IllegalArgumentException("공유 문자열을 쓰는 엑셀 파일은 읽지 못합니다");
                        }
                        String ref = reader.getAttributeValue(null, "r");
                        column = ref == null ? column + 1 : columnIndex(ref);
                    } else if (name.equals("v") || name.equals("t")) {
                        text = new StringBuilder();
                    }
                } else if (event == XMLStreamConstants.CHARACTERS && text != null) {
                    text.append(reader.getText());
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    String name = reader.getLocalName();
                    if ((name.equals("v") || name.equals("t")) && text != null) {
                        cells.merge(column, text.toString(), String::concat);
                        text = null;
                    } else if (name.equals("row")) {
                        if (columns == null) {
                            columns = headerOf(cells);
                        } else {
                            Row row = rowOf(cells, columns);
                            if (row != null) {
                                onRow.accept(row);
                            }
                        }
                    }
                }
            }
        } catch (XMLStreamException e) {
            throw new IllegalArgumentException("엑셀 파일을 읽지 못했습니다: " + e.getMessage(), e);
        }
        if (columns == null) {
            throw new IllegalArgumentException("머리말 줄(단지코드)을 찾지 못했습니다");
        }
    }

    /** @return 머리말 줄이면 열 이름 → 위치. 아니면 null */
    private static Map<String, Integer> headerOf(Map<Integer, String> cells) {
        Map<String, Integer> columns = new HashMap<>();
        cells.forEach((index, value) -> columns.putIfAbsent(value.strip(), index));
        if (!columns.containsKey(CODE)) {
            return null;
        }
        for (String required : REQUIRED) {
            if (!columns.containsKey(required)) {
                throw new IllegalArgumentException("파일에 '" + required + "' 열이 없습니다");
            }
        }
        return columns;
    }

    private static Row rowOf(Map<Integer, String> cells, Map<String, Integer> columns) {
        String code = text(cells, columns, CODE);
        if (code == null) {
            return null;
        }
        return new Row(code, text(cells, columns, ADDRESS), text(cells, columns, ROAD_ADDRESS),
                date(text(cells, columns, APPROVED_DATE)), number(text(cells, columns, DONGS)),
                number(text(cells, columns, HOUSEHOLDS)), number(text(cells, columns, PARKING)));
    }

    private static String text(Map<Integer, String> cells, Map<String, Integer> columns, String name) {
        String value = cells.get(columns.get(name));
        if (value == null) {
            return null;
        }
        value = value.strip();
        return value.isEmpty() ? null : value;
    }

    /** "150.0" 처럼 소수로 적힌 수도 받는다. 수가 아니거나 음수면 null */
    static Integer number(String value) {
        if (value == null) {
            return null;
        }
        try {
            BigDecimal number = new BigDecimal(value);
            return number.signum() < 0 ? null : number.intValue();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static LocalDate date(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value, BASIC_DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** "AB12" → 27 (0부터 센다) */
    static int columnIndex(String cellRef) {
        int index = 0;
        for (int i = 0; i < cellRef.length(); i++) {
            char c = cellRef.charAt(i);
            if (c < 'A' || c > 'Z') {
                break;
            }
            index = index * 26 + (c - 'A' + 1);
        }
        return index - 1;
    }

    static LocalDate fileDateOf(String fileName) {
        Matcher matcher = FILE_DATE.matcher(fileName);
        return matcher.find() ? date(matcher.group(1)) : null;
    }
}
