package com.realestate.transaction.controller;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * 서버 전체에서 동시에 도는 마커 조회의 수를 묶는다. 자리가 없으면 잠깐 기다리고, 그래도 없으면 503.
 * 이유: 가장 넓은 범위의 조회 하나가 메모리를 200MB 쯤 써서, 4개가 겹치면 백엔드의 메모리(768MB)가 차서 다른 조회까지 멈춘다.
 * 호출 제한(nginx)은 주소(IP)마다 세므로 여러 곳에서 같이 부르는 것은 막지 못한다.
 */
@Component
class MarkerQueryLimit {

    private static final int MAX_CONCURRENT = 2;
    /** 기다리는 시간과 조회 시간 제한(query.timeout-seconds)을 더해도 nginx 가 끊는 20초보다 짧아야 한다 */
    private static final Duration MAX_WAIT = Duration.ofSeconds(8);

    private final Semaphore permits;
    private final Duration maxWait;

    MarkerQueryLimit() {
        this(MAX_CONCURRENT, MAX_WAIT);
    }

    MarkerQueryLimit(int maxConcurrent, Duration maxWait) {
        // 먼저 온 요청부터 자리를 준다
        this.permits = new Semaphore(maxConcurrent, true);
        this.maxWait = maxWait;
    }

    <T> T run(Supplier<T> query) {
        if (!acquire()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "지도 조회가 몰려 잠시 뒤에 다시 불러야 합니다");
        }
        try {
            return query.get();
        } finally {
            permits.release();
        }
    }

    private boolean acquire() {
        try {
            return permits.tryAcquire(maxWait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
