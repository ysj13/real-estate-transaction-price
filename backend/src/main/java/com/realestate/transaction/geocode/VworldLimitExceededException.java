package com.realestate.transaction.geocode;

/** 브이월드 하루 호출 한도를 넘었을 때. 다시 불러도 소용없으므로 그날의 작업을 멈춘다. */
public class VworldLimitExceededException extends VworldApiException {

    public VworldLimitExceededException(String message) {
        super("브이월드 하루 호출 한도 초과: " + message);
    }
}
