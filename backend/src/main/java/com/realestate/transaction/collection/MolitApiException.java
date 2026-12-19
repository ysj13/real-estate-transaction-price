package com.realestate.transaction.collection;

import lombok.Getter;

/** 실거래가 API 가 오류를 돌려줬거나 응답을 읽지 못했을 때. */
@Getter
public class MolitApiException extends RuntimeException {

    /** API 의 결과 코드. 예: 22(하루 호출 한도 초과), 30(등록되지 않은 키). 코드를 알 수 없으면 null */
    private final String resultCode;

    public MolitApiException(String resultCode, String message) {
        super("실거래가 API 오류 [" + resultCode + "] " + message);
        this.resultCode = resultCode;
    }

    public MolitApiException(String message, Throwable cause) {
        super(message, cause);
        this.resultCode = null;
    }
}
