package com.realestate.transaction.register;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RegisterSourceRowsTest {

    /** 2026년 11월분 총괄표제부 파일의 한 줄 (대구 달성군). */
    private static final String RECAP_LINE = "1000000000000004052716|1|일반|1|총괄표제부|1|신대장|대구광역시 달성군 하빈면 봉촌리 705-1번지"
            + "|대구광역시 달성군 하빈남로 331-35 (하빈면 봉촌리)||27710|33029|0|0705|0001||||0|277103148043|33001|0|331|35"
            + "|2061|397.6|19.29|397.6|397.6|19.29|03000|제1종근린생활시설|제1종근린생활시설(소매점)|0|0|2|0|0|3|0|0|0|0|0|0|3|37.5"
            + "|20240115|20240415|20240715|2024|3480343|종합민원과|1101|1101|0||0|0||0||0|20240716";

    /** 2026년 11월분 표제부 파일의 한 줄 (서울 종로구). */
    private static final String TITLE_LINE = "1002116991|1|일반|2|일반건축물|서울특별시 종로구 창신동 583-52번지|서울특별시 종로구 창신길 68 (창신동)"
            + "||11110|17400|0|0583|0052||||0|111104100453|17401|0|68|||0|주건축물|74.4|42.21|56.73|163.95|121.74|163.63"
            + "|21|철근콘크리트구조|철근콘크리트라멘조|01000|단독주택|주택, 점포|10|(철근)콘크리트|스라브|0|1|0|3|1|0|0|0|0|163.95"
            + "|0|0|0|0|2|0|1|0|||19810506||||||0||0|0||0||0|20220813|0|";

    @Test
    void 총괄표제부_한_줄을_테이블의_칸_순서대로_바꾼다() {
        Map<String, String> row = byColumn(RegisterSourceRows.RECAP_TITLE_COLUMNS,
                RegisterSourceRows.recapTitle(RECAP_LINE.split("\\|", -1)));

        assertThat(row).containsEntry("register_key", "1000000000000004052716")
                .containsEntry("sigungu_code", "27710")
                .containsEntry("legal_dong_code", "33029")
                .containsEntry("pnu", "2771033029107050001")
                .containsEntry("road_address", "대구광역시 달성군 하빈남로 331-35 (하빈면 봉촌리)")
                .containsEntry("building_name", null)
                .containsEntry("land_area", "2061")
                .containsEntry("building_coverage_ratio", "19.29")
                .containsEntry("floor_area_ratio", "19.29")
                .containsEntry("main_purpose_code", "03000")
                .containsEntry("household_count", "0")
                .containsEntry("main_building_count", "2")
                .containsEntry("parking_count", "3")
                .containsEntry("permit_date", "2024-01-15")
                .containsEntry("approved_date", "2024-07-15")
                .containsEntry("created_date", "2024-07-16");
    }

    @Test
    void 표제부_한_줄을_테이블의_칸_순서대로_바꾸고_주차대수는_네_가지를_더한다() {
        Map<String, String> row = byColumn(RegisterSourceRows.TITLE_COLUMNS,
                RegisterSourceRows.title(TITLE_LINE.split("\\|", -1)));

        assertThat(row).containsEntry("register_key", "1002116991")
                .containsEntry("is_collective", "f")
                .containsEntry("pnu", "1111017400105830052")
                .containsEntry("lot_address", "서울특별시 종로구 창신동 583-52번지")
                .containsEntry("dong_name", "")
                .containsEntry("is_main_building", "t")
                .containsEntry("building_coverage_ratio", "56.73")
                .containsEntry("floor_area_ratio", "163.63")
                .containsEntry("structure_name", "철근콘크리트구조")
                .containsEntry("main_purpose_code", "01000")
                .containsEntry("main_purpose_name", "단독주택")
                .containsEntry("household_count", "0")
                .containsEntry("family_count", "1")
                .containsEntry("ground_floor_count", "3")
                .containsEntry("underground_floor_count", "1")
                .containsEntry("parking_count", "3")
                .containsEntry("permit_date", null)
                .containsEntry("approved_date", "1981-05-06")
                .containsEntry("created_date", "2022-08-13");
    }

    @Test
    void 열이_모자란_줄은_버린다() {
        String[] shortLine = "a|b|c".split("\\|", -1);

        assertThat(RegisterSourceRows.recapTitle(shortLine)).isNull();
        assertThat(RegisterSourceRows.title(shortLine)).isNull();
        assertThat(RegisterSourceRows.unit(shortLine)).isNull();
        assertThat(RegisterSourceRows.attachedParcel(shortLine)).isNull();
    }

    @Test
    void 필지_번호_열한째_자리는_대지면_1이고_산이면_2다() {
        assertThat(RegisterSourceRows.pnuOf("00000", "10300", "0", "0012", "0000")).isEqualTo("0000010300100120000");
        assertThat(RegisterSourceRows.pnuOf("00000", "10300", "1", "0012", "0000")).isEqualTo("0000010300200120000");
        assertThat(RegisterSourceRows.pnuOf("00000", "10300", "", "0012", "0000")).isNull();
    }

    @Test
    void 대지_구분이_대지나_산이_아니면_필지_번호를_만들지_않는다() {
        assertThat(RegisterSourceRows.pnuOf("00000", "10300", "2", "0000", "0000")).isNull();
        assertThat(RegisterSourceRows.pnuOf("00000", "10300", "2", "0012", "0000")).isNull();
        assertThat(RegisterSourceRows.pnuOf("00000", "10400", "9", "0119", "0000")).isNull();
    }

    @Test
    void 번이_0000이면_필지_번호를_만들지_않는다() {
        assertThat(RegisterSourceRows.pnuOf("00000", "10300", "0", "0000", "0000")).isNull();
        assertThat(RegisterSourceRows.pnuOf("00000", "10300", "1", "0000", "0005")).isNull();
    }

    @Test
    void 필지를_가리키지_못하는_표제부는_필지_번호만_비우고_부속지번은_버린다() {
        String[] title = TITLE_LINE.split("\\|", -1);
        title[11] = "0000";
        String[] attached = new String[33];
        Arrays.fill(attached, "");
        attached[0] = "A-1";
        attached[8] = attached[23] = "00000";
        attached[9] = attached[24] = "10300";
        attached[10] = "0";
        attached[11] = "0012";
        attached[12] = "0000";
        attached[25] = "2";
        attached[26] = attached[27] = "0000";

        assertThat(byColumn(RegisterSourceRows.TITLE_COLUMNS, RegisterSourceRows.title(title)))
                .containsEntry("register_key", "1002116991")
                .containsEntry("pnu", null);
        assertThat(RegisterSourceRows.attachedParcel(attached)).isNull();
    }

    @Test
    void 없는_날짜는_비우고_읽을_수_없는_개수는_0으로_본다() {
        assertThat(RegisterSourceRows.date("19810506")).isEqualTo("1981-05-06");
        assertThat(RegisterSourceRows.date("19930000")).isNull();
        assertThat(RegisterSourceRows.date("00000803")).isNull();
        assertThat(RegisterSourceRows.date(" ")).isNull();
        assertThat(RegisterSourceRows.count(" 12 ")).isEqualTo(12);
        assertThat(RegisterSourceRows.count("")).isZero();
        assertThat(RegisterSourceRows.count("없음")).isZero();
    }

    @Test
    void 지상의_계단과_복도만_공급면적에_드는_공용_부분이다() {
        assertThat(RegisterSourceRows.isResidentialCommon("지상", "계단실")).isTrue();
        assertThat(RegisterSourceRows.isResidentialCommon("지상", "ELEV홀")).isTrue();
        assertThat(RegisterSourceRows.isResidentialCommon("지하", "계단실")).isFalse();
        assertThat(RegisterSourceRows.isResidentialCommon("지상", "지하주차장")).isFalse();
        assertThat(RegisterSourceRows.isResidentialCommon("지상", "관리실, 복도")).isFalse();
    }

    /** 칸 이름과 값을 짝짓는다. 값의 수가 칸의 수와 다르면 COPY 가 받지 못하므로 같이 확인한다. */
    private static Map<String, String> byColumn(String columns, String[] row) {
        String[] names = columns.split(",");
        assertThat(row).hasSize(names.length);
        Map<String, String> values = new HashMap<>();
        for (int i = 0; i < names.length; i++) {
            values.put(names[i].strip(), row[i]);
        }
        return values;
    }
}
