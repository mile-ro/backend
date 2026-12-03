package com.example.demo.global.exception;

/** 에러 응답 본문. code는 프론트가 분기에 쓰고, message는 화면에 그대로 보여 줘도 되는 문장. */
public record ErrorResponse(String code, String message) {

    public static ErrorResponse of(ErrorCode errorCode) {
        return new ErrorResponse(errorCode.name(), errorCode.getMessage());
    }
}
