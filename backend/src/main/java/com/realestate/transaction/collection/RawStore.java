package com.realestate.transaction.collection;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 외부 API 응답을 받은 그대로 보존하는 원본 저장소 (raw.api_response 테이블).
 * 읽는 곳은 거래 반영(TradeApplyService)과 다시 반영 실행기(TradeReapplyRunner)뿐이다. 화면용 서비스와 API 는 쓰지 않는다.
 * 한 번에 수백 건을 넣기 때문에 JPA 대신 JdbcTemplate 의 묶음 저장을 쓴다
 * (ID 가 IDENTITY 방식이면 JPA 는 한 건씩 저장한다).
 */
@Repository
@RequiredArgsConstructor
public class RawStore {

    private final JdbcTemplate jdbcTemplate;

    /**
     * 같은 (source, requestKey) 의 기존 원본을 모두 지우고 새로 넣는다. 여러 번 실행해도 결과가 같다.
     * 지우기와 넣기를 한 트랜잭션으로 묶는다. 넣다가 실패하면 기존 원본이 그대로 남는다.
     *
     * @param source     어떤 API 인지. 예: MOLIT_APARTMENT_TRADE
     * @param requestKey 조회 조건. 예: 11680-202610
     * @param payloads   응답 항목 1건씩의 JSON 문자열
     * @return 넣은 건수
     */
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

    /** 한 조회 조건의 원본을 넣은 순서대로 읽는다. 없으면 빈 목록. */
    @Transactional(readOnly = true)
    public List<String> findPayloads(String source, String requestKey) {
        return jdbcTemplate.queryForList(
                "select cast(payload as text) from raw.api_response where source = ? and request_key = ? order by id",
                String.class, source, requestKey);
    }

    /** 한 API 의 원본이 있는 조회 조건을 모두 읽는다. 글자순이라 시군구 코드, 계약년월 순서다. */
    @Transactional(readOnly = true)
    public List<String> findRequestKeys(String source) {
        return jdbcTemplate.queryForList(
                "select distinct request_key from raw.api_response where source = ? order by request_key",
                String.class, source);
    }
}
