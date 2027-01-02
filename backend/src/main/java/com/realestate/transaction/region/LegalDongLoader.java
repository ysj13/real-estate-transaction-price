package com.realestate.transaction.region;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 법정동 파일을 legal_dong 에 넣는다. 파일이 전체 목록이라 있던 줄을 모두 지우고 다시 넣는다. */
@Service
@RequiredArgsConstructor
public class LegalDongLoader {

    private static final int BATCH_SIZE = 1000;

    private final JdbcTemplate jdbcTemplate;

    /** 넣은 결과. count 는 넣은 줄 수(시도·시군구·읍면동·리 모두)다. */
    public record Result(int count) {
    }

    /**
     * 파일의 법정동을 전부 넣고 보여 주는 시군구 이름을 정한다. 한 트랜잭션이라 중간에 실패하면 아무것도 바뀌지 않는다.
     * 파일이 없거나 법정동 파일이 아니면 IllegalArgumentException.
     */
    @Transactional
    public Result load(Path file) {
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("파일이 없습니다: " + file);
        }
        List<LegalDongRow> rows = LegalDongFileReader.read(file);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("법정동 파일에 법정동이 한 줄도 없습니다: " + file);
        }
        jdbcTemplate.update("delete from legal_dong");
        jdbcTemplate.batchUpdate("""
                insert into legal_dong (sigungu_code, legal_dong_code, sido_name, sigungu_name, eup_myeon_dong_name, ri_name,
                                        sequence_number, created_date)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, rows, BATCH_SIZE, (statement, row) -> {
            statement.setString(1, row.sigunguCode());
            statement.setString(2, row.legalDongCode());
            statement.setString(3, row.sidoName());
            statement.setString(4, row.sigunguName());
            statement.setString(5, row.eupMyeonDongName());
            statement.setString(6, row.riName());
            statement.setObject(7, row.sequenceNumber());
            statement.setDate(8, row.createdDate() == null ? null : Date.valueOf(row.createdDate()));
        });
        // 구가 있는 시의 구는 "수원시장안구" 처럼 붙여 적혀 있다. 같은 시도에 이름이 그 앞부분과 같은 시군구(수원시)가 있으면 그 뒤를 띄운다
        jdbcTemplate.update("""
                update legal_dong dong
                set sigungu_display_name = coalesce(
                        (select city.sigungu_name || ' ' || substr(dong.sigungu_name, length(city.sigungu_name) + 1)
                         from legal_dong city
                         where city.legal_dong_code = '00000' and city.sido_name = dong.sido_name
                           and city.sigungu_name <> dong.sigungu_name and starts_with(dong.sigungu_name, city.sigungu_name)),
                        dong.sigungu_name)
                where dong.sigungu_name is not null
                """);
        return new Result(rows.size());
    }
}
