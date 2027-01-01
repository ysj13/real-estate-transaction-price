package com.realestate.transaction.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.realestate.transaction.exception.GlobalExceptionHandler;
import java.sql.Connection;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * 조회 시간 제한. 다른 연결이 거래 테이블을 잠가 조회를 기다리게 만들고, 정한 시간 뒤에 멈추는지 본다.
 * 잠금은 되돌리면 풀리고 자료는 바꾸지 않는다. 테스트가 트랜잭션을 열면 조회가 그 안에서 돌아 제한이 걸리지 않으므로 @Transactional 을 붙이지 않는다.
 */
@SpringBootTest(properties = "query.timeout-seconds=1")
class QueryTimeoutTest {

    @Autowired
    private MapController mapController;

    @Autowired
    private DataSource dataSource;

    @Test
    @Timeout(10)
    void 조회가_정한_시간을_넘기면_멈추고_503() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(mapController).setControllerAdvice(new GlobalExceptionHandler()).build();
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            try {
                statement.execute("lock table sale_transaction in access exclusive mode");
                mockMvc.perform(get("/api/map/markers")
                                .param("swLat", "37.0").param("swLng", "125.0").param("neLat", "37.1").param("neLng", "125.1"))
                        .andExpect(status().isServiceUnavailable());
            } finally {
                connection.rollback();
            }
        }
    }
}
