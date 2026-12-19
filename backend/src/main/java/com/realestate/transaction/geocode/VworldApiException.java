package com.realestate.transaction.geocode;

/** 브이월드 API 호출이 실패했거나 오류 응답이 왔을 때. */
public class VworldApiException extends RuntimeException {

    public VworldApiException(String message) {
        super(message);
    }
}
