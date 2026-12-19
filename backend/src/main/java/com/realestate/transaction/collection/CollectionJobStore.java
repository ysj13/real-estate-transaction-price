package com.realestate.transaction.collection;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 수집 작업(collection_job) 테이블을 읽고 쓴다. 작업 하나는 시군구 하나의 한 계약월이다.
 * 상태는 PENDING(대기) → RUNNING(실행 중) → SUCCEEDED(성공) 또는 FAILED(실패).
 */
@Repository
@RequiredArgsConstructor
public class CollectionJobStore {

    private final JdbcTemplate jdbcTemplate;

    /** 실행할 작업 하나. */
    public record Job(long id, String sigunguCode, String dealYearMonth) {
    }

    /** 실패한 작업 하나 (상태 조회용). */
    public record FailedJob(String sigunguCode, String dealYearMonth, String errorMessage) {
    }

    /**
     * 수집 대상(collection_target) 중 켜져 있는 시군구 전부에 대해 한 계약월의 작업을 대기 상태로 만든다.
     * 이미 있는 작업은 다시 대기로 돌린다 (재수집). 실행 중인 작업은 건드리지 않는다.
     *
     * @return 대기로 만든 작업 수
     */
    public int enqueue(String source, String dealYearMonth) {
        return jdbcTemplate.update("""
                insert into collection_job (source, sigungu_code, deal_year_month)
                select ?, sigungu_code, ? from collection_target where is_active
                on conflict (source, sigungu_code, deal_year_month)
                do update set status = 'PENDING', error_message = null, started_at = null, finished_at = null
                where collection_job.status <> 'RUNNING'
                """, source, dealYearMonth);
    }

    /** 다음에 실행할 대기 작업. 최근 계약월부터, 같은 달 안에서는 시군구 코드 순서로 고른다. */
    public Optional<Job> findNextPending(String source) {
        List<Job> jobs = jdbcTemplate.query("""
                select id, sigungu_code, deal_year_month from collection_job
                where source = ? and status = 'PENDING'
                order by deal_year_month desc, sigungu_code
                limit 1
                """,
                (rs, rowNum) -> new Job(rs.getLong("id"), rs.getString("sigungu_code"), rs.getString("deal_year_month")),
                source);
        return jobs.stream().findFirst();
    }

    public void markRunning(long id) {
        jdbcTemplate.update(
                "update collection_job set status = 'RUNNING', started_at = now(), finished_at = null, error_message = null where id = ?",
                id);
    }

    public void markSucceeded(long id, int itemCount) {
        jdbcTemplate.update(
                "update collection_job set status = 'SUCCEEDED', item_count = ?, finished_at = now() where id = ?",
                itemCount, id);
    }

    public void markFailed(long id, String errorMessage) {
        jdbcTemplate.update(
                "update collection_job set status = 'FAILED', error_message = ?, finished_at = now() where id = ?",
                errorMessage, id);
    }

    /** 하루 한도에 걸려 끝내지 못한 작업을 다시 대기로 돌린다. */
    public void markPending(long id) {
        jdbcTemplate.update(
                "update collection_job set status = 'PENDING', started_at = null where id = ?", id);
    }

    /** 서버가 꺼지면서 실행 중으로 남은 작업을 대기로 되돌린다. 실행기를 시작할 때 부른다. */
    public int resetRunning(String source) {
        return jdbcTemplate.update(
                "update collection_job set status = 'PENDING', started_at = null where source = ? and status = 'RUNNING'",
                source);
    }

    /** 실패한 작업을 모두 다시 대기로 돌린다. */
    public int retryFailed(String source) {
        return jdbcTemplate.update(
                "update collection_job set status = 'PENDING', error_message = null where source = ? and status = 'FAILED'",
                source);
    }

    /** 상태별 작업 수. */
    public Map<String, Integer> countByStatus(String source) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        jdbcTemplate.query(
                "select status, count(*) as job_count from collection_job where source = ? group by status order by status",
                rs -> {
                    counts.put(rs.getString("status"), rs.getInt("job_count"));
                }, source);
        return counts;
    }

    public List<FailedJob> findFailed(String source, int limit) {
        return jdbcTemplate.query("""
                select sigungu_code, deal_year_month, error_message from collection_job
                where source = ? and status = 'FAILED'
                order by deal_year_month desc, sigungu_code
                limit ?
                """,
                (rs, rowNum) -> new FailedJob(rs.getString("sigungu_code"), rs.getString("deal_year_month"), rs.getString("error_message")),
                source, limit);
    }
}
