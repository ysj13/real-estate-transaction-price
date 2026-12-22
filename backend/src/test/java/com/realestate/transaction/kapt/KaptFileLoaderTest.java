package com.realestate.transaction.kapt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class KaptFileLoaderTest {

    private static final String HEADER = row(2, "시도", "단지코드", "단지명", "법정동주소", "도로명주소", "사용승인일", "동수",
            "세대수", "분양세대수", "총주차대수");

    @Test
    void 머리말_이름으로_열을_찾아_단지를_읽는다() {
        String sheet = sheet(row(1, "해당 자료는 매주 금요일에 추출한 자료이며"), HEADER,
                row(3, "서울특별시", "A10022859", "디에이치퍼스티어아이파크", "서울특별시 강남구 개포동 660-4 디에이치퍼스티어아이파크",
                        "서울특별시 강남구 개포로 310", "20231129", "74", "6702.0", "6702.0", "12904"),
                row(4, "서울특별시", "A11007001", "빈칸단지", "", "", "", "", "0.0", "", "모름"));

        List<KaptFileLoader.Row> rows = read(sheet);

        assertThat(rows).containsExactly(
                new KaptFileLoader.Row("A10022859", "서울특별시 강남구 개포동 660-4 디에이치퍼스티어아이파크",
                        "서울특별시 강남구 개포로 310", LocalDate.of(2023, 11, 29), 74, 6702, 12904),
                new KaptFileLoader.Row("A11007001", null, null, null, null, 0, null));
    }

    @Test
    void 필요한_열이_없으면_알린다() {
        String sheet = sheet(row(1, "단지코드", "단지명"), row(2, "A1", "이름"));

        assertThatThrownBy(() -> read(sheet)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("법정동주소");
        assertThatThrownBy(() -> read(sheet(row(1, "아무", "내용")))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("머리말");
    }

    @Test
    void 칸_이름과_파일_이름을_읽는다() {
        assertThat(KaptFileLoader.columnIndex("A1")).isZero();
        assertThat(KaptFileLoader.columnIndex("Z20")).isEqualTo(25);
        assertThat(KaptFileLoader.columnIndex("AB12")).isEqualTo(27);
        assertThat(KaptFileLoader.fileDateOf("20261218_단지_기본정보.xlsx")).isEqualTo(LocalDate.of(2026, 12, 18));
        assertThat(KaptFileLoader.fileDateOf("단지_기본정보.xlsx")).isNull();
        assertThat(KaptFileLoader.number("150.0")).isEqualTo(150);
        assertThat(KaptFileLoader.number("-1")).isNull();
    }

    private static List<KaptFileLoader.Row> read(String sheet) {
        List<KaptFileLoader.Row> rows = new ArrayList<>();
        KaptFileLoader.read(new ByteArrayInputStream(sheet.getBytes(StandardCharsets.UTF_8)), rows::add);
        return rows;
    }

    private static String sheet(String... rows) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>"
                + String.join("", rows) + "</sheetData></worksheet>";
    }

    /** 실제 파일처럼 글은 inlineStr 로, 빈 칸은 내용 없는 c 로 적는다. */
    private static String row(int number, String... values) {
        StringBuilder row = new StringBuilder("<row r=\"" + number + "\">");
        for (int i = 0; i < values.length; i++) {
            String ref = (char) ('A' + i) + String.valueOf(number);
            row.append(values[i].isEmpty()
                    ? "<c r=\"" + ref + "\"></c>"
                    : "<c r=\"" + ref + "\" t=\"inlineStr\"><is><t>" + values[i] + "</t></is></c>");
        }
        return row.append("</row>").toString();
    }

    @Test
    void 주소에서_지번을_뽑는다() {
        assertThat(KaptFileLoader.jibunOf("서울특별시 강남구 개포동 660-4 디에이치퍼스티어아이파크")).isEqualTo("660-4");
        assertThat(KaptFileLoader.jibunOf("서울특별시 구로구 구로동 1279- 우민늘푸른아파트")).isEqualTo("1279");
        assertThat(KaptFileLoader.jibunOf("경기도 화성효행구 봉담읍 와우리 237 봉담신일해피트리2차")).isEqualTo("237");
        assertThat(KaptFileLoader.jibunOf("경기도 양평군 강상면 병산리 산12-3 어느아파트")).isEqualTo("산12-3");
        assertThat(KaptFileLoader.jibunOf("서울특별시 도봉구 창동 창동삼성")).isNull();
        assertThat(KaptFileLoader.jibunOf(null)).isNull();
    }
}
