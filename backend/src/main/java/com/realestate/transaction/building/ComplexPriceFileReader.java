package com.realestate.transaction.building;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 브이월드 공동주택가격정보 파일(AL_D167_시도_날짜.zip)을 읽는다.
 * zip 안에 csv 하나가 들어 있고, CP949 에 쉼표로 나뉘며 첫 줄이 머리글이다. 호 하나가 한 줄이다.
 * 풀면 수백 MB 라서 압축을 풀지 않고 한 줄씩 읽는다. 칸은 머리글의 이름으로 찾는다.
 */
final class ComplexPriceFileReader {

    static final Charset CHARSET = Charset.forName("MS949");

    private static final String PNU_HEADER = "고유번호";
    private static final String COMPLEX_CODE_HEADER = "공동주택코드";
    private static final String COMPLEX_TYPE_HEADER = "공동주택구분명";

    /**
     * 호 한 줄에서 쓰는 칸.
     *
     * @param pnu             필지 번호 19자리 (고유번호). 비어 있는 줄이 있다
     * @param complexCode     공동주택코드. 같은 값이면 한 단지다
     * @param complexTypeName 공동주택구분명. 아파트, 다세대, 빌라
     */
    record Row(String pnu, String complexCode, String complexTypeName) {
    }

    private ComplexPriceFileReader() {
    }

    /**
     * zip 안 csv 의 줄을 차례로 넘긴다. 머리글 줄은 넘기지 않는다.
     *
     * @param onRow 한 줄을 받는다. false 를 돌려주면 거기서 멈춘다
     * @return 읽은 줄 수 (머리글 제외)
     * @throws IllegalArgumentException zip 안에 csv 가 없거나 머리글에 쓰는 칸이 없을 때
     */
    static long readEach(Path zip, Predicate<Row> onRow) {
        try (ZipFile file = new ZipFile(zip.toFile(), CHARSET)) {
            ZipEntry entry = file.stream()
                    .filter(e -> !e.isDirectory() && e.getName().toLowerCase().endsWith(".csv"))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("zip 안에 csv 파일이 없습니다: " + zip));
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(file.getInputStream(entry), CHARSET), 1 << 16)) {
                String header = reader.readLine();
                if (header == null) {
                    throw new IllegalArgumentException("머리글 줄이 없습니다: " + zip);
                }
                List<String> names = split(header);
                int pnu = column(names, PNU_HEADER, zip);
                int complexCode = column(names, COMPLEX_CODE_HEADER, zip);
                int complexType = column(names, COMPLEX_TYPE_HEADER, zip);
                int needed = Math.max(pnu, Math.max(complexCode, complexType));

                long lines = 0;
                String line;
                while ((line = reader.readLine()) != null) {
                    lines++;
                    List<String> values = split(line);
                    // 칸이 모자란 깨진 줄은 필지 번호가 없는 줄로 넘겨 받는 쪽이 건너뛰게 한다
                    Row row = values.size() > needed
                            ? new Row(values.get(pnu).trim(), values.get(complexCode).trim(), values.get(complexType).trim())
                            : new Row("", "", "");
                    if (!onRow.test(row)) {
                        break;
                    }
                }
                return lines;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("공동주택가격정보 파일을 읽지 못했습니다: " + zip, e);
        }
    }

    /**
     * csv 한 줄을 칸으로 나눈다. 큰따옴표로 감싼 칸 안의 쉼표는 구분자가 아니고, 그 안의 "" 는 큰따옴표 한 글자다.
     * 단지 이름에 쉼표가 들어간 줄이 있어서 필요하다. 예: "중앙그린빌라(A,B)동"
     */
    static List<String> split(String line) {
        List<String> values = new ArrayList<>(24);
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c != '"') {
                    value.append(c);
                } else if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    value.append('"');
                    i++;
                } else {
                    quoted = false;
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                values.add(value.toString());
                value.setLength(0);
            } else {
                value.append(c);
            }
        }
        values.add(value.toString());
        return values;
    }

    private static int column(List<String> names, String name, Path zip) {
        for (int i = 0; i < names.size(); i++) {
            if (names.get(i).trim().equals(name)) {
                return i;
            }
        }
        throw new IllegalArgumentException("머리글에 " + name + " 칸이 없습니다: " + zip);
    }
}
