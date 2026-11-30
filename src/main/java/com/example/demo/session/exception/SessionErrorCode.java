package com.example.demo.session.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum SessionErrorCode implements ErrorCode {
    USER_REQUIRED("사용자 없이는 세션을 만들 수 없습니다."),
    TOKEN_HASH_REQUIRED("토큰 해시 없이는 세션을 만들 수 없습니다."),
    INVALID_TOKEN_HASH("토큰 해시는 64자리 hex여야 합니다."),
    EXPIRES_AT_REQUIRED("만료 시각 없이는 세션을 만들 수 없습니다."),
    CREATED_AT_REQUIRED("생성 시각 없이는 세션을 만들 수 없습니다."),
    EXPIRES_BEFORE_CREATED("만료 시각은 생성 시각보다 뒤여야 합니다."),
    ALREADY_REVOKED("이미 강제 종료된 세션입니다."),
    REVOKED_AT_REQUIRED("종료 시각 없이는 세션을 강제 종료할 수 없습니다."),
    CHECKED_AT_REQUIRED("확인 시각 없이는 세션이 유효한지 판단할 수 없습니다.");

    private final String message;
}
