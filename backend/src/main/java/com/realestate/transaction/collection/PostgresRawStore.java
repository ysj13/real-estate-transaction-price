package com.realestate.transaction.collection;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * raw.api_response 테이블에 원본을 저장한다.
 * 한 번에 수백 건을 넣기 때문에 JPA 대신 JdbcTemplate 의 묶음 저장을 쓴다
 * (ID 가 IDENTITY 방식이면 JPA 는 한 건씩 저장한다).
 */
@Repository
@RequiredArgsConstructor
public class PostgresRawStore implements RawStore {

    private final JdbcTemplate jdbcTemplate;

    /** 지우기와 넣기를 한 트랜잭션으로 묶는다. 넣다가 실패하면 기존 원본이 그대로 남는다. */
    @Override
    @Transactional
    public int replace(String source, String requestKey, List<String> payloads) {
        jdbcTemplate.update("delete from raw.api_response where source = ? and request_key = ?", source, requestKey);
        jdbcTemplate.batchUpdate(
                "insert into raw.api_response (source, request_key, payload) values (?, ?, cast(? as jsonb))",
                payloads,
                payloads.size(),
                (statement, payload) -> {
                    statement.setString(1, source);
                    statement.setString(2, requestKey);
                    statement.setString(3, payload);
                });
        return payloads.size();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findPayloads(String source, String requestKey) {
        return jdbcTemplate.queryForList(
                "select cast(payload as text) from raw.api_response where source = ? and request_key = ? order by id",
                String.class, source, requestKey);
    }
}
