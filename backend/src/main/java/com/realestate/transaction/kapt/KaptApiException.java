package com.realestate.transaction.kapt;

/** K-apt API 호출이 실패했을 때. */
public class KaptApiException extends RuntimeException {

    public KaptApiException(String message) {
        super(message);
    }
}
