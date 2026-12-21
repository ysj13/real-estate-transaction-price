package com.realestate.transaction.register;

import static org.assertj.core.api.Assertions.assertThat;

import com.realestate.transaction.register.BuildingRegisterLoader.Progress;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 작은 대장 파일을 임시 폴더에 만들어 개발 DB 에 넣어 본다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class BuildingRegisterLoaderTest {

    /** 실제로 없는 시군구 코드(00000)라 진짜 단지와 겹치지 않는다. */
    private static final String PNU = "0000000000100010002";

    @Autowired
    private BuildingRegisterLoader registerLoader;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @TempDir
    private Path directory;

    private long buildingId;

    @BeforeEach
    void 주차대수만_아는_테스트용_단지를_만든다() {
        buildingId = insertBuilding();
        jdbcTemplate.update("update building set parking_count = 77 where id = ?", buildingId);
    }

    @Test
    void 대표_지번이_같은_대장_줄을_모아_단지에_넣는다() throws IOException {
        zip(BuildingRegisterLoader.RECAP_FILE, recapLine("0001", "0002", 0, 0));
        zip(BuildingRegisterLoader.TITLE_FILE,
                titleLine("0001", "0002", "101동", 40, "20100302"),
                titleLine("0001", "0002", "102동", 50, "20100302"),
                titleLine("0001", "0002", "관리동", 0, "20100302"),
                titleLine("0009", "0009", "다른 대지", 999, "20000101"),
                "깨진|줄");

        registerLoader.run(directory);

        Map<String, Object> row = jdbcTemplate.queryForMap("""
                select household_count, dong_count, parking_count, building_coverage_ratio, floor_area_ratio, approved_date
                from building where id = ?
                """, buildingId);
        assertThat(row.get("household_count")).isEqualTo(90);
        assertThat(row.get("dong_count")).isEqualTo(2);
        // 대장에 주차대수가 없으면 원래 값을 둔다
        assertThat(row.get("parking_count")).isEqualTo(77);
        assertThat(row.get("building_coverage_ratio").toString()).isEqualTo("20.50");
        assertThat(row.get("floor_area_ratio").toString()).isEqualTo("249.90");
        assertThat(row.get("approved_date").toString()).isEqualTo("2010-03-02");
        Progress progress = registerLoader.progress();
        assertThat(progress.stopReason()).isEqualTo("끝까지 처리함");
        assertThat(progress.linesRead()).isEqualTo(6);
    }

    @Test
    void 같은_PNU를_쓰는_단지가_둘이면_둘_다_건너뛴다() throws IOException {
        long other = insertBuilding();
        zip(BuildingRegisterLoader.RECAP_FILE, recapLine("0001", "0002", 300, 400));
        zip(BuildingRegisterLoader.TITLE_FILE, titleLine("0001", "0002", "101동", 300, "20100302"));
        int sharedBefore = sharedCount();

        registerLoader.run(directory);

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from building where id in (?, ?) and household_count is null", Integer.class, buildingId, other))
                .isEqualTo(2);
        assertThat(sharedBefore).isGreaterThanOrEqualTo(2);
        assertThat(registerLoader.progress().sharedPnu()).isEqualTo(sharedBefore);
    }

    private int sharedCount() {
        return jdbcTemplate.queryForObject("""
                select coalesce(sum(n), 0) from (
                    select count(*) as n from building_address where is_main and pnu is not null group by pnu having count(*) > 1
                ) x
                """, Integer.class);
    }

    private long insertBuilding() {
        long id = jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name, jibun, road_address)
                values ('APT', '테스트', '00000', '00000', '테스트동', '1-2', '테스트로 3')
                returning id
                """, Long.class);
        jdbcTemplate.update("insert into building_address (building_id, pnu, is_main) values (?, ?, true)", id, PNU);
        return id;
    }

    private void zip(String name, String... lines) throws IOException {
        try (OutputStream out = Files.newOutputStream(directory.resolve(name));
             ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("mart.txt"));
            zip.write(String.join("\r\n", lines).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    /** 총괄표제부 64열. 쓰는 열만 채운다. */
    private static String recapLine(String bun, String ji, int households, int parking) {
        String[] c = new String[64];
        Arrays.fill(c, "");
        c[10] = "00000";
        c[11] = "00000";
        c[12] = "0";
        c[13] = bun;
        c[14] = ji;
        c[33] = String.valueOf(households);
        c[38] = String.valueOf(parking);
        return String.join("|", c);
    }

    /** 표제부 77열. 쓰는 열만 채운다. */
    private static String titleLine(String bun, String ji, String dongName, int households, String approvedDay) {
        String[] c = new String[77];
        Arrays.fill(c, "");
        c[8] = "00000";
        c[9] = "00000";
        c[10] = "0";
        c[11] = bun;
        c[12] = ji;
        c[22] = dongName;
        c[27] = "20.5";
        c[30] = "249.9";
        c[40] = String.valueOf(households);
        c[60] = approvedDay;
        return String.join("|", c);
    }
}
