package com.realestate.transaction.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 마커 조회의 동시 수 제한. DB 를 쓰지 않는다. */
class MarkerQueryLimitTest {

    private final MarkerQueryLimit limit = new MarkerQueryLimit(1, Duration.ofMillis(50));

    @Test
    void 자리가_없으면_기다리다가_503_이고_끝나면_다시_받는다() {
        limit.run(() -> {
            assertThatThrownBy(() -> limit.run(() -> "겹친 조회"))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
            return null;
        });

        assertThat(limit.run(() -> "다음 조회")).isEqualTo("다음 조회");
    }

    @Test
    void 조회가_실패해도_자리를_돌려준다() {
        assertThatThrownBy(() -> limit.run(() -> {
            throw new IllegalStateException();
        })).isInstanceOf(IllegalStateException.class);

        assertThat(limit.run(() -> "다음 조회")).isEqualTo("다음 조회");
    }
}
