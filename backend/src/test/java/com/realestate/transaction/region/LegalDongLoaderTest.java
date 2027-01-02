package com.realestate.transaction.region;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 법정동 파일 적재. 받은 파일과 칸 이름이 같은 작은 파일을 만들어 넣어 보고 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class LegalDongLoaderTest {

    private static final String HEADER = "법정동코드,시도명,시군구명,읍면동명,리명,순번,생성일자";

    @Autowired
    LegalDongLoader loader;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @TempDir
    Path directory;

    @Test
    void 파일의_법정동을_받은_그대로_넣고_있던_줄은_지운다() throws IOException {
        jdbcTemplate.update("insert into legal_dong (sigungu_code, legal_dong_code, sido_name) values ('00000', '00000', '전에있던시도')");
        // 받은 파일처럼 맨 앞에 바이트 순서 표시가 있다
        Path file = write("\uFEFF" + HEADER,
                "4100000000,경기도,,,,41,1988-04-23",
                "4136000000,경기도,남양주시,,,17,1988-04-23",
                "4136025600,경기도,남양주시,화도읍,,13,1995-01-01",
                "4136025621,경기도,남양주시,화도읍,마석우리,1,1995-01-01",
                "");

        assertThat(loader.load(file)).isEqualTo(new LegalDongLoader.Result(4));

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("select * from legal_dong order by sigungu_code, legal_dong_code");
        assertThat(rows).hasSize(4);
        assertThat(rows.get(0)).containsEntry("sigungu_code", "41000").containsEntry("legal_dong_code", "00000")
                .containsEntry("sido_name", "경기도").containsEntry("sigungu_name", null).containsEntry("sigungu_display_name", null)
                .containsEntry("eup_myeon_dong_name", null).containsEntry("sequence_number", 41);
        assertThat(rows.get(1)).containsEntry("sigungu_code", "41360").containsEntry("legal_dong_code", "00000")
                .containsEntry("sigungu_name", "남양주시").containsEntry("sigungu_display_name", "남양주시");
        assertThat(rows.get(3)).containsEntry("legal_dong_code", "25621").containsEntry("eup_myeon_dong_name", "화도읍")
                .containsEntry("ri_name", "마석우리").containsEntry("sequence_number", 1);
        assertThat(rows.get(3).get("created_date").toString()).isEqualTo("1995-01-01");
    }

    @Test
    void 구가_있는_시의_구는_보여_주는_이름에서_시_이름_뒤를_띄운다() throws IOException {
        // 양주시는 남양주시의 앞부분이 아니고, 다른 시도의 수원시는 보지 않는다
        Path file = write(HEADER,
                "4111000000,경기도,수원시,,,1,1988-04-23",
                "4111100000,경기도,수원시장안구,,,2,1988-07-01",
                "4111112900,경기도,수원시장안구,파장동,,0,2003-11-24",
                "4136000000,경기도,남양주시,,,17,1988-04-23",
                "4163000000,경기도,양주시,,,30,2003-10-19",
                "0011100000,다른도,수원시장안구,,,1,1988-07-01");

        loader.load(file);

        assertThat(jdbcTemplate.queryForList("""
                select sigungu_code || legal_dong_code || ' ' || sigungu_name || ' → ' || sigungu_display_name
                from legal_dong order by sigungu_code, legal_dong_code
                """, String.class)).containsExactly(
                "0011100000 수원시장안구 → 수원시장안구",
                "4111000000 수원시 → 수원시",
                "4111100000 수원시장안구 → 수원시 장안구",
                "4111112900 수원시장안구 → 수원시 장안구",
                "4136000000 남양주시 → 남양주시",
                "4163000000 양주시 → 양주시");
    }

    @Test
    void 법정동_파일이_아니거나_읽을_수_없는_줄이_있으면_거절하고_있던_줄을_그대로_둔다() throws IOException {
        jdbcTemplate.update("insert into legal_dong (sigungu_code, legal_dong_code, sido_name) values ('00000', '00000', '전에있던시도')");

        assertThatThrownBy(() -> loader.load(write("코드,이름", "1100000000,서울특별시")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("법정동 파일이 아닙니다");
        assertThatThrownBy(() -> loader.load(write(HEADER, "11000,서울특별시,,,,11,1988-04-23")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2번째 줄");
        assertThatThrownBy(() -> loader.load(write(HEADER, "1100000000,\"서울,특별시\",,,,11,1988-04-23")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2번째 줄");
        assertThatThrownBy(() -> loader.load(write(HEADER)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("한 줄도 없습니다");
        assertThatThrownBy(() -> loader.load(directory.resolve("없는파일.csv")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("파일이 없습니다");

        assertThat(jdbcTemplate.queryForObject("select count(*) from legal_dong where sido_name = '전에있던시도'", Integer.class)).isEqualTo(1);
    }

    private Path write(String... lines) throws IOException {
        Path file = Files.createTempFile(directory, "legal-dong", ".csv");
        Files.write(file, List.of(lines));
        return file;
    }
}
