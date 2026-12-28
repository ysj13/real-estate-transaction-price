package com.realestate.transaction.roadaddress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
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

/** 건물DB 파일 적재. 받은 파일과 꼴이 같은 작은 zip 을 만들어 넣어 보고 끝나면 되돌린다. 없는 시군구 00000 을 쓴다. */
@SpringBootTest
@Transactional
class RoadAddressBuildingLoaderTest {

    private static final Charset CHARSET = Charset.forName("MS949");
    private static final String SIGUNGU = "00000";

    @Autowired
    RoadAddressBuildingLoader loader;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @TempDir
    Path directory;

    @Test
    void 건물_파일의_대상_시군구_줄만_받은_그대로_넣고_있던_줄은_지운다() throws IOException {
        jdbcTemplate.update("""
                insert into road_address_building (building_management_number, sigungu_code, pnu, is_apartment_house)
                values ('전에있던줄', ?, '0000000000100010000', false)
                """, SIGUNGU);
        Path zip = write(Map.of(
                "build_seoul.txt", List.of(
                        line("0000000000", "0", "1016", "2", "대치동삼성3차아파트301동", "301동", "M-1", "대치동삼성3차아파트", "1"),
                        line("0000000000", "1", "12", "0", "", "", "M-2", "", "0"),
                        // 대상이 아닌 시군구의 줄은 넣지 않는다
                        line("9999900000", "0", "1", "0", "남의건물", "", "M-3", "남의건물", "1")),
                "build_incheon.txt", List.of(line("0000000001", "0", "5", "10", "", "", "M-4", "오번지 오피스텔", "0")),
                // 건물 파일이 아닌 것은 읽지 않는다
                "jibun_seoul.txt", List.of("0000000000|관련지번"),
                "road_code_total.txt", List.of("도로명코드")));

        assertThat(loader.load(zip, Set.of(SIGUNGU))).isEqualTo(new RoadAddressBuildingLoader.Result(2, 3));

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "select * from road_address_building where sigungu_code = ? order by building_management_number", SIGUNGU);
        assertThat(rows).extracting(row -> row.get("building_management_number")).containsExactly("M-1", "M-2", "M-4");
        assertThat(rows.get(0)).containsEntry("pnu", "0000000000110160002").containsEntry("register_building_name", "대치동삼성3차아파트301동")
                .containsEntry("detail_building_name", "301동").containsEntry("sigungu_building_name", "대치동삼성3차아파트")
                .containsEntry("is_apartment_house", true);
        // 산 지번은 필지 번호의 열한째 자리가 2 이고, 빈 칸은 null 이다
        assertThat(rows.get(1)).containsEntry("pnu", "0000000000200120000").containsEntry("register_building_name", null)
                .containsEntry("sigungu_building_name", null).containsEntry("is_apartment_house", false);
        assertThat(rows.get(2)).containsEntry("pnu", "0000000001100050010").containsEntry("sigungu_building_name", "오번지 오피스텔");
    }

    @Test
    void 건물_파일이_없는_zip_은_거절한다() throws IOException {
        Path zip = write(Map.of("other.txt", List.of("아무 글")));

        assertThatThrownBy(() -> loader.load(zip, Set.of(SIGUNGU)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("건물DB 파일이 아닙니다");
    }

    @Test
    void 칸_수가_다른_파일은_거절한다() throws IOException {
        Path zip = write(Map.of("build_seoul.txt", List.of("0000000000|칸이|모자란|줄")));

        assertThatThrownBy(() -> loader.load(zip, Set.of(SIGUNGU)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("건물DB 파일이 아닙니다");
    }

    @Test
    void 파일이_없으면_거절한다() {
        assertThatThrownBy(() -> loader.load(directory.resolve("없는 파일.zip"), Set.of(SIGUNGU)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("파일이 없습니다");
    }

    /** 건물DB 의 한 줄 (31칸). 쓰는 칸만 채운다. */
    private static String line(String legalDongCode, String mountain, String mainNumber, String subNumber, String registerBuildingName,
                               String detailBuildingName, String managementNumber, String sigunguBuildingName, String apartmentHouse) {
        String[] columns = new String[31];
        java.util.Arrays.fill(columns, "");
        columns[0] = legalDongCode;
        columns[5] = mountain;
        columns[6] = mainNumber;
        columns[7] = subNumber;
        columns[13] = registerBuildingName;
        columns[14] = detailBuildingName;
        columns[15] = managementNumber;
        columns[25] = sigunguBuildingName;
        columns[26] = apartmentHouse;
        return String.join("|", columns);
    }

    private Path write(Map<String, List<String>> files) throws IOException {
        Path zip = Files.createTempFile(directory, "building-db", ".zip");
        try (OutputStream out = Files.newOutputStream(zip); ZipOutputStream zipOut = new ZipOutputStream(out, CHARSET)) {
            for (Map.Entry<String, List<String>> file : files.entrySet()) {
                zipOut.putNextEntry(new ZipEntry(file.getKey()));
                zipOut.write(String.join("\r\n", file.getValue()).getBytes(CHARSET));
                zipOut.closeEntry();
            }
        }
        return zip;
    }
}
