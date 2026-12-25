package com.realestate.transaction.nearby;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 지하철역 파일 적재. 받은 파일과 칸 이름이 같은 작은 엑셀 파일을 만들어 넣어 보고 끝나면 되돌린다. */
@SpringBootTest
@Transactional
class SubwayStationLoaderTest {

    private static final List<String> HEADER = List.of("역번호", "역사명", "노선번호", "노선명", "영문역사명", "한자역사명", "환승역구분",
            "환승노선번호", "환승노선명", "역위도", "역경도", "운영기관명", "역사도로명주소", "역사전화번호", "데이터기준일자");

    @Autowired
    SubwayStationLoader loader;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @TempDir
    Path directory;

    @Test
    void 파일의_역을_받은_그대로_넣고_있던_줄은_지운다() throws IOException {
        jdbcTemplate.update("insert into subway_station (station_name) values ('전에있던역')");
        // 좌표는 글자로 적힌 줄과 숫자로 적힌 줄이 섞여 있다. 빈 칸은 null 로 넣는다
        Path file = write(HEADER, List.of(
                new Object[] {"D004", "신사", "I11D1", "신분당선", "Sinsa", "新沙", "도시철도 환승역", "", "", "37.516125263312901",
                        "127.019760916726", "경기도 신분당선", "서울특별시 강남구 강남대로 620-2", "02) 810-5870", "2025-04-08"},
                new Object[] {"0819", "장지", "S1108", "8호선", "Jangji", "", "일반역", "", "", 37.478609, 127.126229,
                        "서울교통공사", "", "", 46191.0},
                // 좌표를 수로 읽을 수 없는 줄은 좌표 없이 넣는다
                new Object[] {"X001", "좌표틀린역", "", "", "", "", "", "", "", "미정", "", "", "", "", ""},
                new Object[] {"", "", "", "", "", "", "", "", "", "", "", "", "", "", ""}));

        assertThat(loader.load(file)).isEqualTo(new SubwayStationLoader.Result(3, 1));

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("select * from subway_station order by station_number desc");
        assertThat(rows).extracting(row -> row.get("station_name")).containsExactly("좌표틀린역", "신사", "장지");
        assertThat(rows.remove(0).get("latitude")).isNull();
        assertThat(rows.get(0)).containsEntry("station_number", "D004").containsEntry("line_number", "I11D1")
                .containsEntry("line_name", "신분당선").containsEntry("transfer_type", "도시철도 환승역")
                .containsEntry("operator_name", "경기도 신분당선").containsEntry("road_address", "서울특별시 강남구 강남대로 620-2")
                .containsEntry("base_date", "2025-04-08");
        assertThat(rows.get(0).get("latitude").toString()).isEqualTo("37.5161253");
        assertThat(rows.get(0).get("longitude").toString()).isEqualTo("127.0197609");
        assertThat(rows.get(1).get("latitude").toString()).isEqualTo("37.4786090");
        assertThat(rows.get(1).get("road_address")).isNull();
        assertThat(rows.get(1).get("base_date")).isEqualTo("46191");
    }

    @Test
    void 필요한_칸이_없는_파일은_거절하고_있던_줄을_그대로_둔다() throws IOException {
        jdbcTemplate.update("insert into subway_station (station_name) values ('전에있던역')");
        Path file = write(List.of("역사명", "노선명"), List.<Object[]>of(new Object[] {"신사", "신분당선"}));

        assertThatThrownBy(() -> loader.load(file)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("칸이 없습니다");
        assertThatThrownBy(() -> loader.load(directory.resolve("없는파일.xlsx"))).isInstanceOf(IllegalArgumentException.class);

        assertThat(jdbcTemplate.queryForObject("select count(*) from subway_station where station_name = '전에있던역'", Integer.class))
                .isEqualTo(1);
    }

    private Path write(List<String> header, List<Object[]> rows) throws IOException {
        Path file = Files.createTempFile(directory, "stations", ".xlsx");
        try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream output = Files.newOutputStream(file)) {
            Sheet sheet = workbook.createSheet();
            Row first = sheet.createRow(0);
            for (int column = 0; column < header.size(); column++) {
                first.createCell(column).setCellValue(header.get(column));
            }
            for (int index = 0; index < rows.size(); index++) {
                Row row = sheet.createRow(index + 1);
                Object[] values = rows.get(index);
                for (int column = 0; column < values.length; column++) {
                    if (values[column] instanceof Double number) {
                        row.createCell(column).setCellValue(number);
                    } else {
                        row.createCell(column).setCellValue((String) values[column]);
                    }
                }
            }
            workbook.write(output);
        }
        return file;
    }
}
