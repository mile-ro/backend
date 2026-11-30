package com.example.demo.user.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum UserErrorCode implements ErrorCode {
    INVALID_EMAIL("이메일 형식이 올바르지 않습니다."),
    INVALID_KAKAO_ID("카카오 ID는 양수여야 합니다."),
    CREATED_AT_REQUIRED("생성 시각은 필수입니다.");

    private final String message;
}
