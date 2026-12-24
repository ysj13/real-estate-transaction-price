package com.realestate.transaction.building;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestate.transaction.building.ComplexPriceFileReader.Row;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ComplexPriceFileReaderTest {

    static final String HEADER = "고유번호,법정동코드,법정동명,특수지구분코드,특수지구분명,지번,기준연도,기준월,공동주택코드,"
            + "공동주택구분코드,공동주택구분명,특수지명,공동주택명,동명,층명,호명,전용면적,공시가격,데이터기준일자";

    @TempDir
    private Path directory;

    @Test
    void 머리글_이름으로_칸을_찾아_호를_차례로_넘긴다() throws IOException {
        Path zip = zip(directory.resolve("AL_D167_00_20260101.zip"), HEADER,
                line("0000000000100010000", "C1", "아파트"),
                line("", "C2", "다세대"),
                line("0000000000100030000", "C3", "빌라"));

        List<Row> rows = new ArrayList<>();
        long lines = ComplexPriceFileReader.readEach(zip, rows::add);

        assertThat(lines).isEqualTo(3);
        assertThat(rows).containsExactly(
                new Row("0000000000100010000", "C1", "아파트"),
                new Row("", "C2", "다세대"),
                new Row("0000000000100030000", "C3", "빌라"));
    }

    @Test
    void 칸의_순서가_달라도_머리글_이름으로_찾는다() throws IOException {
        Path zip = zip(directory.resolve("AL_D167_00_20260101.zip"), "공동주택구분명,공동주택명,공동주택코드,고유번호",
                "아파트,\"시험(A,B)동\",C1,0000000000100010000");

        List<Row> rows = new ArrayList<>();
        ComplexPriceFileReader.readEach(zip, rows::add);

        assertThat(rows).containsExactly(new Row("0000000000100010000", "C1", "아파트"));
    }

    @Test
    void 칸이_모자란_줄은_필지_번호가_없는_줄로_넘긴다() throws IOException {
        Path zip = zip(directory.resolve("AL_D167_00_20260101.zip"), HEADER, "깨진,줄");

        List<Row> rows = new ArrayList<>();
        ComplexPriceFileReader.readEach(zip, rows::add);

        assertThat(rows).containsExactly(new Row("", "", ""));
    }

    @Test
    void 받는_쪽이_false_를_돌려주면_거기서_멈춘다() throws IOException {
        Path zip = zip(directory.resolve("AL_D167_00_20260101.zip"), HEADER,
                line("0000000000100010000", "C1", "아파트"),
                line("0000000000100020000", "C1", "아파트"));

        long lines = ComplexPriceFileReader.readEach(zip, row -> false);

        assertThat(lines).isEqualTo(1);
    }

    @Test
    void 머리글에_쓰는_칸이_없으면_예외() throws IOException {
        Path zip = zip(directory.resolve("AL_D167_00_20260101.zip"), "고유번호,공동주택코드", "0000000000100010000,C1");

        assertThatThrownBy(() -> ComplexPriceFileReader.readEach(zip, row -> true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("공동주택구분명");
    }

    @Test
    void 큰따옴표로_감싼_칸의_쉼표는_구분자가_아니다() {
        assertThat(ComplexPriceFileReader.split("1,\"중앙그린빌라(A,B)동\",,\"그는 \"\"집\"\"이라 했다\","))
                .containsExactly("1", "중앙그린빌라(A,B)동", "", "그는 \"집\"이라 했다", "");
    }

    /** 실제 파일과 같은 19칸짜리 호 한 줄. 단지 이름에 쉼표를 넣어 큰따옴표로 감싼다. */
    static String line(String pnu, String complexCode, String complexTypeName) {
        return String.join(",", pnu, "0000000000", "테스트시 테스트구 시험동", "1", "일반", "1", "2026", "01",
                complexCode, "1", complexTypeName, "", "\"시험(A,B)동\"", "", "1", "101", "84.9", "100000000", "2026-11-20");
    }

    /** 실제 파일처럼 zip 안에 같은 이름의 CP949 csv 하나를 넣는다. */
    static Path zip(Path zip, String... lines) throws IOException {
        try (OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream entries = new ZipOutputStream(out)) {
            entries.putNextEntry(new ZipEntry(zip.getFileName().toString().replace(".zip", ".csv")));
            entries.write(String.join("\r\n", lines).getBytes(ComplexPriceFileReader.CHARSET));
            entries.closeEntry();
        }
        return zip;
    }
}
