package com.realestate.transaction.nearby;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 지하철역 파일을 subway_station 에 넣는다. 파일이 전체 목록이라 있던 줄을 모두 지우고 다시 넣는다. */
@Service
@RequiredArgsConstructor
public class SubwayStationLoader {

    private final JdbcTemplate jdbcTemplate;

    /** 넣은 결과. count 는 넣은 줄 수, withoutCoordinates 는 그중 좌표가 비었거나 수로 읽을 수 없어 좌표 없이 넣은 줄 수다. */
    public record Result(int count, int withoutCoordinates) {
    }

    /**
     * 파일의 역을 전부 넣는다. 좌표가 없는 역도 넣지만 가까운 역 조회에는 나오지 않는다. 한 트랜잭션이라 중간에 실패하면 아무것도 바뀌지 않는다.
     * 파일이 없거나 지하철역 파일이 아니면 IllegalArgumentException.
     */
    @Transactional
    public Result load(Path file) {
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("파일이 없습니다: " + file);
        }
        List<SubwayStationRow> rows = SubwayStationFileReader.read(file);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("지하철역 파일에 역이 한 줄도 없습니다: " + file);
        }
        jdbcTemplate.update("delete from subway_station");
        jdbcTemplate.batchUpdate("""
                insert into subway_station (station_number, station_name, line_number, line_name, transfer_type,
                                            latitude, longitude, operator_name, road_address, base_date)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, rows, rows.size(), (statement, row) -> {
            statement.setString(1, row.stationNumber());
            statement.setString(2, row.stationName());
            statement.setString(3, row.lineNumber());
            statement.setString(4, row.lineName());
            statement.setString(5, row.transferType());
            statement.setBigDecimal(6, row.latitude());
            statement.setBigDecimal(7, row.longitude());
            statement.setString(8, row.operatorName());
            statement.setString(9, row.roadAddress());
            statement.setString(10, row.baseDate());
        });
        int withoutCoordinates = (int) rows.stream().filter(row -> row.latitude() == null || row.longitude() == null).count();
        return new Result(rows.size(), withoutCoordinates);
    }
}
