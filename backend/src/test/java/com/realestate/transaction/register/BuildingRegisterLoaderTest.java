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
    void 테스트용_단지를_만든다() {
        buildingId = insertBuilding();
    }

    @Test
    void 대표_지번이_같은_대장_줄을_모아_넣고_건물_기본정보를_다시_계산한다() throws IOException {
        zip(BuildingRegisterLoader.RECAP_FILE, recapLine("0001", "0002", 0, 0));
        zip(BuildingRegisterLoader.TITLE_FILE,
                titleLine("0001", "0002", "101동", 40, "20100302"),
                titleLine("0001", "0002", "102동", 50, "20100302"),
                titleLine("0001", "0002", "관리동", 0, "20100302"),
                titleLine("0009", "0009", "다른 대지", 999, "20000101"),
                "깨진|줄");

        registerLoader.run(directory);

        Map<String, Object> register = jdbcTemplate.queryForMap("select * from building_register where building_id = ?", buildingId);
        assertThat(register).containsEntry("household_count", 90).containsEntry("is_split_by_dong", false)
                .containsEntry("dong_count", 2).containsEntry("parking_count", null);
        Map<String, Object> row = jdbcTemplate.queryForMap("select * from building where id = ?", buildingId);
        assertThat(row).containsEntry("household_count", 90).containsEntry("household_count_source", "REGISTER")
                .containsEntry("dong_count", 2).containsEntry("parking_count", null);
        assertThat(row.get("building_coverage_ratio").toString()).isEqualTo("20.50");
        assertThat(row.get("floor_area_ratio").toString()).isEqualTo("249.90");
        assertThat(row.get("approved_date").toString()).isEqualTo("2010-03-02");
        Progress progress = registerLoader.progress();
        assertThat(progress.stopReason()).isEqualTo("끝까지 처리함");
        assertThat(progress.linesRead()).isEqualTo(6);
    }

    @Test
    void 같은_PNU를_쓰는_단지는_거래된_동으로_정확히_나눠질_때만_세대수를_넣는다() throws IOException {
        long other = insertBuilding();
        trade(buildingId, "101");
        trade(other, "102동");
        zip(BuildingRegisterLoader.RECAP_FILE, recapLine("0001", "0002", 300, 400));
        zip(BuildingRegisterLoader.TITLE_FILE,
                titleLine("0001", "0002", "101동", 100, "20100302"),
                titleLine("0001", "0002", "102동", 200, "20100302"));

        registerLoader.run(directory);

        assertThat(jdbcTemplate.queryForMap("select * from building where id = ?", buildingId))
                .containsEntry("household_count", 100).containsEntry("household_count_source", "REGISTER_DONG")
                .containsEntry("dong_count", null).containsEntry("approved_date", null);
        assertThat(jdbcTemplate.queryForMap("select * from building where id = ?", other))
                .containsEntry("household_count", 200).containsEntry("household_count_source", "REGISTER_DONG");
    }

    @Test
    void 같은_PNU를_쓰는_단지가_나눠지지_않으면_둘_다_건너뛴다() throws IOException {
        long other = insertBuilding();
        trade(buildingId, "101");
        zip(BuildingRegisterLoader.RECAP_FILE, recapLine("0001", "0002", 300, 400));
        zip(BuildingRegisterLoader.TITLE_FILE,
                titleLine("0001", "0002", "101동", 100, "20100302"),
                titleLine("0001", "0002", "102동", 200, "20100302"));

        registerLoader.run(directory);

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from building where id in (?, ?) and household_count is null", Integer.class, buildingId, other))
                .isEqualTo(2);
    }

    private void trade(long building, String dong) {
        long source = jdbcTemplate.queryForObject("""
                insert into trade_source (building_id, housing_type, source_seq, source_name)
                values (?, 'APT', ?, '테스트') returning id
                """, Long.class, building, "T-" + building + "-" + dong);
        jdbcTemplate.update("""
                insert into sale_transaction (building_id, trade_source_id, housing_type, sigungu_code, deal_year_month,
                                              deal_date, deal_amount, dong)
                values (?, ?, 'APT', '00000', '202601', date '2026-01-02', 10000, ?)
                """, building, source, dong);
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
