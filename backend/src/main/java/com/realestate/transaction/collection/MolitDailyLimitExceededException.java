package com.realestate.transaction.collection;

/** 하루 호출 한도를 넘었을 때 (결과 코드 22). 더 호출해도 모두 실패하므로 수집을 멈추고 다음 날 이어서 한다. */
public class MolitDailyLimitExceededException extends MolitApiException {

    public static final String RESULT_CODE = "22";

    public MolitDailyLimitExceededException(String message) {
        super(RESULT_CODE, message);
    }
}
