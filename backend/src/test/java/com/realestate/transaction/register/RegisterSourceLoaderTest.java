package com.realestate.transaction.register;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 작은 대장 파일 네 개를 임시 폴더에 만들어 개발 DB 에 넣어 본다. 테스트가 끝나면 되돌린다.
 * 시군구 00000 에 필지 넷을 둔다: 1 아파트(상가동 포함), 2 단독주택, 3 근린생활시설만, 4 오피스텔.
 */
@SpringBootTest
@Transactional
class RegisterSourceLoaderTest {

    private static final String SIGUNGU = "00000";

    @Autowired
    private RegisterSourceLoader loader;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @TempDir
    private Path directory;

    @Test
    void 폐쇄말소대장은_말소된_호만_말소일과_함께_전유부_묶음에_넣는다() throws IOException {
        zip(RegisterSourceLoader.RECAP_TITLE_FILE);
        zip(RegisterSourceLoader.ATTACHED_PARCEL_FILE);
        zip(RegisterSourceLoader.TITLE_FILE,
                title("T-1", SIGUNGU, "0001", "101동", "02000"));
        zip(RegisterSourceLoader.UNIT_FILE,
                unit("0001", "101동", "101", "1", "지상", "02001", "아파트", "84.9"),
                unit("0005", "", "1", "1", "지상", "03001", "소매점", "30"));
        zip(RegisterSourceLoader.CLOSED_UNIT_FILE,
                closed(unit("0001", "101동", "101", "1", "지상", "02002", "연립주택", "49.5"), "2", "20230405"),
                closed(unit("0001", "101동", "101", "2", "지상", "02002", "계단실", "10"), "2", "20230405"),
                closed(unit("0001", "101동", "102", "1", "지상", "02002", "연립주택", "49.5"), "6", "20230405"),
                // 대장을 합치느라 닫은 줄(폐쇄, 일부폐쇄)과 말소일을 읽을 수 없는 줄은 넣지 않는다
                closed(unit("0001", "101동", "103", "1", "지상", "02002", "연립주택", "49.5"), "1", "20230405"),
                closed(unit("0001", "101동", "104", "1", "지상", "02002", "연립주택", "49.5"), "7", "20230405"),
                closed(unit("0001", "101동", "105", "1", "지상", "02002", "연립주택", "49.5"), "2", ""),
                closed(unit("0005", "", "101", "1", "지상", "02002", "연립주택", "33"), "2", "20210607"));

        loader.run(directory, Set.of(SIGUNGU));
        loader.run(directory, Set.of(SIGUNGU));

        // 같은 필지에 같은 동·호 이름이 있어도 지금 있는 호와 말소된 호는 따로 묶인다.
        // 5번지는 말소된 주택 호만 있는 필지라서 지금 있는 상가 호와 표제부는 들어가지 않는다
        assertThat(jdbcTemplate.queryForList("""
                select pnu || ' ' || main_purpose_code || ' ' || exclusive_area || ' ' || unit_count || ' ' || supply_area || ' '
                       || coalesce(closed_date::text, '')
                  from register_unit_area where sigungu_code = ? order by pnu, main_purpose_code
                """, String.class, SIGUNGU)).containsExactly(
                "0000000000100010000 02001 84.9000 1 84.90 ",
                "0000000000100010000 02002 49.5000 2 54.50 2023-04-05",
                "0000000000100050000 02002 33.0000 1 33.00 2021-06-07");
        assertThat(keys("register_title")).containsExactly("T-1");
    }

    @Test
    void 주거_필지의_대장_줄만_넣고_전유부는_묶어_넣는다() throws IOException {
        zip(RegisterSourceLoader.RECAP_TITLE_FILE,
                recapTitle("R-1", SIGUNGU, "0001", "02000", "3"),
                recapTitle("R-3", SIGUNGU, "0003", "03000", "0"),
                recapTitle("R-9", "99999", "0001", "02000", "5"),
                "깨진|줄");
        zip(RegisterSourceLoader.TITLE_FILE,
                title("T-1", SIGUNGU, "0001", "101동", "02000"),
                title("T-1", SIGUNGU, "0001", "101동", "02000"),
                title("T-1S", SIGUNGU, "0001", "상가동", "03000"),
                title("T-2", SIGUNGU, "0002", "", "01000"),
                title("T-3", SIGUNGU, "0003", "", "03000"),
                title("T-4", SIGUNGU, "0004", "", "14000"),
                title("T-9", "99999", "0001", "", "02000"));
        zip(RegisterSourceLoader.UNIT_FILE,
                unit("0001", "101동", "101", "1", "지상", "02001", "아파트", "84.9"),
                unit("0001", "101동", "101", "2", "지상", "02001", "계단실", "20.1"),
                unit("0001", "101동", "101", "2", "지하", "02001", "지하주차장", "30"),
                unit("0001", "101동", "102", "2", "지상", "02001", "복도", "20.1"),
                unit("0001", "101동", "102", "1", "지상", "02001", "아파트", "84.9"),
                unit("0001", "101동", "201", "1", "지상", "02001", "아파트", "59.5"),
                unit("0001", "상가동", "1", "1", "지상", "03001", "소매점", "30"),
                unit("0003", "", "1", "1", "지상", "03001", "소매점", "40"),
                unit("0004", "", "301", "1", "지상", "14202", "오피스텔", "20.5"),
                unit("0004", "", "302", "1", "지상", "14999", "기타업무시설", "20.5"),
                unit("0004", "", "302", "1", "지상", "14202", "오피스텔", "20.5"));
        zip(RegisterSourceLoader.ATTACHED_PARCEL_FILE,
                attached("R-1", "0001", "0000", "0001", "0001"),
                attached("R-1", "0001", "0000", "0001", "0001"),
                attached("R-1", "0001", "0000", "0001", "0000"),
                attached("R-3", "0003", "0000", "0003", "0001"));
        zip(RegisterSourceLoader.CLOSED_UNIT_FILE);

        loader.run(directory, Set.of(SIGUNGU));
        loader.run(directory, Set.of(SIGUNGU));

        assertThat(keys("register_recap_title")).containsExactly("R-1");
        assertThat(keys("register_title")).containsExactly("T-1", "T-1S", "T-2", "T-4");

        Map<String, Object> apartmentDong = jdbcTemplate.queryForMap(
                "select * from register_title where register_key = 'T-1'");
        assertThat(apartmentDong).containsEntry("pnu", "0000000000100010000")
                .containsEntry("dong_name", "101동")
                .containsEntry("is_collective", true)
                .containsEntry("is_main_building", true)
                .containsEntry("household_count", 3)
                .containsEntry("parking_count", 7);
        assertThat(apartmentDong.get("approved_date")).hasToString("2001-02-03");
        assertThat(jdbcTemplate.queryForObject(
                "select main_building_count from register_recap_title where register_key = 'R-1'", Integer.class))
                .isEqualTo(3);

        List<String> unitAreas = jdbcTemplate.queryForList("""
                select pnu || ' ' || dong_name || ' ' || main_purpose_code || ' ' || exclusive_area || ' '
                       || unit_count || ' ' || supply_area
                  from register_unit_area where sigungu_code = ? order by pnu, main_purpose_code, exclusive_area
                """, String.class, SIGUNGU);
        assertThat(unitAreas).containsExactly(
                "0000000000100010000 101동 02001 59.5000 1 59.50",
                "0000000000100010000 101동 02001 84.9000 2 105.00",
                "0000000000100010000 상가동 03001 30.0000 1 30.00",
                "0000000000100040000  14202 20.5000 1 20.50",
                // 302호는 넓이가 같은 전유 줄이 둘이다. 용도 코드가 작은 줄(14202)의 용도를 쓴다
                "0000000000100040000  14202 41.0000 1 41.00");

        assertThat(jdbcTemplate.queryForList(
                "select register_key || ' ' || pnu || ' ' || attached_pnu from register_attached_parcel where sigungu_code = ?",
                String.class, SIGUNGU)).containsExactly("R-1 0000000000100010000 0000000000100010001");
        assertThat(loader.progress().stopReason()).isEqualTo("끝까지 처리함");
        assertThat(loader.progress().titles()).isEqualTo(4);
    }

    private List<String> keys(String table) {
        return jdbcTemplate.queryForList(
                "select register_key from " + table + " where sigungu_code = ? order by register_key", String.class, SIGUNGU);
    }

    private void zip(String file, String... lines) throws IOException {
        Files.createDirectories(directory.resolve(file).getParent());
        try (OutputStream out = Files.newOutputStream(directory.resolve(file));
             ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("mart.txt"));
            zip.write(String.join("\r\n", lines).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    /** 지금 대장의 한 줄을 폐쇄말소대장의 줄로 바꾼다. 관리번호 뒤에 구분 코드, 구분 이름, 폐쇄말소일이 들어간다. */
    private static String closed(String line, String kindCode, String closedDate) {
        int firstBar = line.indexOf('|');
        return line.substring(0, firstBar) + "|" + kindCode + "|구분|" + closedDate + line.substring(firstBar);
    }

    /** 총괄표제부 64열. 쓰는 열만 채운다. 대지는 법정동 00000 의 번-0000 이다. */
    private static String recapTitle(String key, String sigungu, String bun, String purposeCode, String mainBuildings) {
        String[] c = blank(64);
        c[0] = key;
        c[10] = sigungu;
        c[11] = "00000";
        c[12] = "0";
        c[13] = bun;
        c[14] = "0000";
        c[30] = purposeCode;
        c[35] = mainBuildings;
        return String.join("|", c);
    }

    /** 표제부 77열. 집합건축물의 주건축물, 세대수 3, 옥외 자주식 주차 7대, 사용승인일 2001-02-03 이다. */
    private static String title(String key, String sigungu, String bun, String dongName, String purposeCode) {
        String[] c = blank(77);
        c[0] = key;
        c[1] = "2";
        c[8] = sigungu;
        c[9] = "00000";
        c[10] = "0";
        c[11] = bun;
        c[12] = "0000";
        c[22] = dongName;
        c[23] = "0";
        c[34] = purposeCode;
        c[40] = "3";
        c[56] = "7";
        c[60] = "20010203";
        return String.join("|", c);
    }

    /** 전유공용면적 39열. exposure 는 1 전유, 2 공용이다. */
    private static String unit(String bun, String dongName, String hoName, String exposure, String floorType,
                               String purposeCode, String use, String area) {
        String[] c = blank(39);
        c[8] = SIGUNGU;
        c[9] = "00000";
        c[10] = "0";
        c[11] = bun;
        c[12] = "0000";
        c[21] = dongName;
        c[22] = hoName;
        c[24] = floorType;
        c[26] = exposure;
        c[34] = purposeCode;
        c[35] = use;
        c[36] = use;
        c[37] = area;
        return String.join("|", c);
    }

    /** 부속지번 33열. 부속지번도 같은 법정동이다. */
    private static String attached(String key, String bun, String ji, String attachedBun, String attachedJi) {
        String[] c = blank(33);
        c[0] = key;
        c[8] = SIGUNGU;
        c[9] = "00000";
        c[10] = "0";
        c[11] = bun;
        c[12] = ji;
        c[23] = SIGUNGU;
        c[24] = "00000";
        c[25] = "0";
        c[26] = attachedBun;
        c[27] = attachedJi;
        return String.join("|", c);
    }

    private static String[] blank(int columns) {
        String[] c = new String[columns];
        Arrays.fill(c, "");
        return c;
    }
}
