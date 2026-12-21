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
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 작은 전유공용면적 파일을 임시 폴더에 만들어 개발 DB 에 넣어 본다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class AreaTypeLoaderTest {

    @Autowired
    private AreaTypeLoader areaTypeLoader;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @TempDir
    private Path directory;

    @Test
    void 호별_면적을_모아_평형별_세대수와_공급면적을_넣는다() throws IOException {
        long buildingId = jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name, jibun, road_address)
                values ('APT', '테스트', '00000', '00000', '테스트동', '1-2', '테스트로 3')
                returning id
                """, Long.class);
        jdbcTemplate.update("insert into building_address (building_id, pnu, is_main) values (?, '0000000000100010002', true)", buildingId);
        jdbcTemplate.update("insert into building_area_type (building_id, exclusive_area, household_count) values (?, 11.11, 9)", buildingId);
        // 파일은 호 순서대로 모여 있지 않다
        zip(line("101동", "101", "1", "지상", "아파트", "아파트", "84.86"),
                line("101동", "102", "1", "지상", "아파트", "아파트", "84.86"),
                line("101동", "101", "2", "각층", "아파트", "계단실", "23.31"),
                line("101동", "101", "2", "지상", "아파트", "벽체", "7.24"),
                line("101동", "101", "2", "지하", "부대시설", "지하주차장", "77.29"),
                line("101동", "102", "2", "각층", "아파트", "계단실", "23.31"),
                line("101동", "102", "2", "지상", "아파트", "벽체", "7.24"),
                line("102동", "101", "1", "지상", "아파트", "아파트", "59.92"),
                line("상가동", "101", "1", "지상", "제1종근린생활시설", "소매점", "33.3"),
                line("상가동", "101", "2", "지상", "제1종근린생활시설", "계단실", "5"),
                "깨진|줄");

        areaTypeLoader.run(directory);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "select exclusive_area, supply_area, household_count from building_area_type where building_id = ? order by exclusive_area",
                buildingId);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("exclusive_area").toString()).isEqualTo("59.92");
        assertThat(rows.get(0).get("supply_area")).isNull();
        assertThat(rows.get(0).get("household_count")).isEqualTo(1);
        assertThat(rows.get(1).get("exclusive_area").toString()).isEqualTo("84.86");
        assertThat(rows.get(1).get("supply_area").toString()).isEqualTo("115.41");
        assertThat(rows.get(1).get("household_count")).isEqualTo(2);
        assertThat(areaTypeLoader.progress().stopReason()).isEqualTo("끝까지 처리함");
        assertThat(areaTypeLoader.progress().linesRead()).isEqualTo(11);
    }

    private void zip(String... lines) throws IOException {
        try (OutputStream out = Files.newOutputStream(directory.resolve(AreaTypeLoader.FILE));
             ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("mart.txt"));
            zip.write(String.join("\r\n", lines).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    /** 전유공용면적 39열. 쓰는 열만 채운다. */
    private static String line(String dong, String ho, String kind, String floorType, String purpose, String use, String area) {
        String[] c = new String[39];
        Arrays.fill(c, "");
        c[8] = "00000";
        c[9] = "00000";
        c[10] = "0";
        c[11] = "0001";
        c[12] = "0002";
        c[21] = dong;
        c[22] = ho;
        c[24] = floorType;
        c[26] = kind;
        c[35] = purpose;
        c[36] = use;
        c[37] = area;
        return String.join("|", c);
    }
}
