package com.example.demo.global.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatusCode;

/** 특정 기능에 속하지 않는 에러. 스프링이 요청을 처리하다 막은 경우와 예상 못 한 서버 오류에 쓴다. */
@Getter
@RequiredArgsConstructor
public enum CommonErrorCode implements ErrorCode {
    INVALID_REQUEST("요청 형식이 올바르지 않습니다."),
    NOT_FOUND("요청한 주소를 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED("이 주소에서 쓸 수 없는 메서드입니다."),
    TOO_MANY_REQUESTS("요청이 너무 많아요. 잠시 후 다시 시도해 주세요."),
    INTERNAL_ERROR("서버에 문제가 생겼습니다. 잠시 후 다시 시도해 주세요.");

    private final String message;

    static CommonErrorCode from(HttpStatusCode status) {
        if (status.is5xxServerError()) return INTERNAL_ERROR;
        return switch (status.value()) {
            case 404 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            default -> INVALID_REQUEST;
        };
    }
}
