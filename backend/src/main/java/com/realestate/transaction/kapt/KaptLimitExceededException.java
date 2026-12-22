package com.realestate.transaction.kapt;

/** 공공데이터포털 하루 호출 한도를 넘었을 때. 다시 불러도 소용없으므로 그날의 작업을 멈춘다. */
public class KaptLimitExceededException extends KaptApiException {

    public KaptLimitExceededException(String message) {
        super("K-apt 하루 호출 한도 초과: " + message);
    }
}
