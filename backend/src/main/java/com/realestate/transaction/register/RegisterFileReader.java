package com.realestate.transaction.register;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 건축HUB 대용량 제공 파일을 읽는다.
 * 파일은 zip 안에 글 파일 하나가 들어 있고, UTF-8 에 열 구분자는 '|' 이며 머리말 줄이 없다.
 * 풀면 수십 GB 가 되는 파일도 있어서 압축을 풀지 않고 한 줄씩 읽는다.
 */
final class RegisterFileReader {

    private RegisterFileReader() {
    }

    /**
     * zip 안 첫 파일의 줄을 차례로 열 배열로 나눠 넘긴다.
     *
     * @param onRow 한 줄을 받는다. false 를 돌려주면 거기서 멈춘다
     * @return 읽은 줄 수
     */
    static long readEach(Path zip, Predicate<String[]> onRow) {
        try (ZipFile file = new ZipFile(zip.toFile())) {
            ZipEntry entry = file.stream()
                    .filter(e -> !e.isDirectory())
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("zip 안에 파일이 없습니다: " + zip));
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(file.getInputStream(entry), StandardCharsets.UTF_8), 1 << 16)) {
                long lines = 0;
                String line;
                while ((line = reader.readLine()) != null) {
                    lines++;
                    if (!onRow.test(line.split("\\|", -1))) {
                        break;
                    }
                }
                return lines;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("대장 파일을 읽지 못했습니다: " + zip, e);
        }
    }
}
