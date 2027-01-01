package com.realestate.transaction.exception;

import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** 컨트롤러 밖으로 나온 예외를 ProblemDetail 응답으로 바꾼다. */
@ControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(BuildingNotFoundException.class)
    public ProblemDetail handleBuildingNotFound(BuildingNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    /** 조회가 정해 둔 시간(application.properties 의 query.*-seconds)을 넘겨 DB 가 멈춘 경우. */
    @ExceptionHandler({QueryTimeoutException.class, TransactionTimedOutException.class})
    public ProblemDetail handleQueryTimeout(Exception e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "조회가 오래 걸려 멈췄습니다");
    }
}
