package com.realestate.transaction;

import org.junit.jupiter.api.Assumptions;
import org.springframework.jdbc.core.JdbcTemplate;

/** 수집한 자료(건물)가 있어야 도는 테스트가 맨 앞에서 부른다. */
public final class CollectedData {

    private CollectedData() {
    }

    /** 건물이 한 줄도 없는 DB(깃허브에서 검사할 때의 빈 DB)에서는 그 테스트를 건너뛴다. */
    public static void assumeLoaded(JdbcTemplate jdbcTemplate) {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbcTemplate.queryForObject("select exists (select 1 from building)", Boolean.class)),
                "수집한 자료가 없는 DB 라서 건너뛴다");
    }
}
