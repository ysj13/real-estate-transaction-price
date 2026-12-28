package com.realestate.transaction.roadaddress;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 주소기반산업지원서비스의 건물DB 전체분 파일을 읽는다.
 * zip 안에 시도마다 build_시도.txt 가 하나씩 있고(관련 지번 jibun_시도.txt, 도로명 코드, 안내 문서도 같이 들어 있다),
 * 글자는 MS949, 열 구분자는 '|' 이며 머리말 줄이 없다. 풀면 1GB 가 넘어서 압축을 풀지 않고 한 줄씩 읽는다.
 */
final class RoadAddressBuildingFileReader {

    private static final Charset CHARSET = Charset.forName("MS949");
    private static final int COLUMN_COUNT = 31;

    private RoadAddressBuildingFileReader() {
    }

    /**
     * 건물 파일(build_*.txt)의 줄을 차례로 넘긴다.
     *
     * @return 읽은 건물 파일 수
     * @throws IllegalArgumentException 줄의 칸 수가 건물DB 와 다를 때
     */
    static int readEach(Path zip, Consumer<RoadAddressBuildingRow> onRow) {
        try (ZipFile file = new ZipFile(zip.toFile(), CHARSET)) {
            List<? extends ZipEntry> entries = file.stream()
                    .filter(entry -> entry.getName().startsWith("build_") && entry.getName().endsWith(".txt"))
                    .toList();
            for (ZipEntry entry : entries) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(entry), CHARSET), 1 << 16)) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String[] columns = line.split("\\|", -1);
                        if (columns.length != COLUMN_COUNT) {
                            throw new IllegalArgumentException("건물DB 파일이 아닙니다 (" + entry.getName() + " 의 칸 수 " + columns.length + "): " + zip);
                        }
                        onRow.accept(RoadAddressBuildingRow.of(columns));
                    }
                }
            }
            return entries.size();
        } catch (IOException e) {
            throw new UncheckedIOException("건물DB 파일을 읽지 못했습니다: " + zip, e);
        }
    }
}
