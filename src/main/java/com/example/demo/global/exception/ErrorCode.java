package com.example.demo.global.exception;

import org.springframework.http.HttpStatus;

public interface ErrorCode {
    String name();

    String getMessage();

    /** 응답 상태 코드. 따로 정하지 않은 업무 에러는 400. */
    default HttpStatus status() {
        return HttpStatus.BAD_REQUEST;
    }
}
