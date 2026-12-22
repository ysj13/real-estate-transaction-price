package com.realestate.transaction.register;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 작은 부속지번 파일을 임시 폴더에 만들어 개발 DB 에 넣어 본다. 테스트가 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class AttachedJibunLoaderTest {

    @Autowired
    private AttachedJibunLoader attachedJibunLoader;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @TempDir
    private Path directory;

    @Test
    void 부속지번이_있는_단지의_필지를_대표_지번과_함께_넣는다() throws IOException {
        long withAttached = building("0000000000100010002");
        long alone = building("0000000000100090000");
        zip(line("0001", "0002", "0", "0001", "0003"),
                line("0001", "0002", "0", "0001", "0003"),
                line("0001", "0002", "1", "0007", "0000"),
                line("0001", "0002", "0", "0001", "0002"),
                line("0555", "0000", "0", "0556", "0000"),
                "깨진|줄");

        attachedJibunLoader.run(directory);
        attachedJibunLoader.run(directory);

        List<String> parcels = jdbcTemplate.queryForList(
                "select pnu from building_parcel where building_id = ? order by pnu", String.class, withAttached);
        assertThat(parcels).containsExactly("0000000000100010002", "0000000000100010003", "0000000000200070000");
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from building_parcel where building_id = ?", Integer.class, alone)).isZero();
        assertThat(attachedJibunLoader.progress().stopReason()).isEqualTo("끝까지 처리함");
        assertThat(attachedJibunLoader.progress().linesRead()).isEqualTo(6);
    }

    private long building(String pnu) {
        long id = jdbcTemplate.queryForObject("""
                insert into building (housing_type, name, sigungu_code, legal_dong_code, legal_dong_name, jibun, road_address)
                values ('APT', '테스트', '00000', '00000', '테스트동', '1-2', '테스트로 3')
                returning id
                """, Long.class);
        jdbcTemplate.update("insert into building_address (building_id, pnu, is_main) values (?, ?, true)", id, pnu);
        return id;
    }

    private void zip(String... lines) throws IOException {
        try (OutputStream out = Files.newOutputStream(directory.resolve(AttachedJibunLoader.FILE));
             ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("mart.txt"));
            zip.write(String.join("\r\n", lines).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    /** 부속지번 33열. 쓰는 열만 채운다. 대지는 00000-00000 의 번-지, 부속지번도 같은 법정동이다. */
    private static String line(String bun, String ji, String attachedLandType, String attachedBun, String attachedJi) {
        String[] c = new String[33];
        Arrays.fill(c, "");
        c[8] = "00000";
        c[9] = "00000";
        c[10] = "0";
        c[11] = bun;
        c[12] = ji;
        c[23] = "00000";
        c[24] = "00000";
        c[25] = attachedLandType;
        c[26] = attachedBun;
        c[27] = attachedJi;
        return String.join("|", c);
    }
}
