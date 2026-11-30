package com.example.demo.emailverification.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum EmailVerificationErrorCode implements ErrorCode {
    USER_REQUIRED("사용자 없이는 이메일 인증을 만들 수 없습니다."),
    EMAIL_REQUIRED("이메일 없이는 이메일 인증을 만들 수 없습니다."),
    INVALID_EMAIL("이메일 형식이 올바르지 않습니다."),
    TOKEN_HASH_REQUIRED("토큰 해시 없이는 이메일 인증을 만들 수 없습니다."),
    INVALID_TOKEN_HASH("토큰 해시는 64자리 hex여야 합니다."),
    PURPOSE_REQUIRED("인증 목적 없이는 이메일 인증을 만들 수 없습니다."),
    LETTER_REQUIRED("편지 없이는 이메일 인증을 만들 수 없습니다."),
    LETTER_NOT_DRAFT("임시저장과 봉인 인증은 봉인 전 편지에만 요청할 수 있습니다."),
    LETTER_NOT_SEALED("보관 인증은 봉인된 편지에만 요청할 수 있습니다."),
    EXPIRES_AT_REQUIRED("만료 시각 없이는 이메일 인증을 만들 수 없습니다."),
    CREATED_AT_REQUIRED("생성 시각 없이는 이메일 인증을 만들 수 없습니다."),
    EXPIRES_BEFORE_CREATED("만료 시각은 생성 시각보다 뒤여야 합니다."),
    ALREADY_USED("이미 사용된 인증입니다."),
    EXPIRED("만료된 인증입니다."),
    USED_AT_REQUIRED("사용 시각 없이는 인증을 사용 처리할 수 없습니다."),
    CHECKED_AT_REQUIRED("확인 시각 없이는 인증이 사용 가능한지 판단할 수 없습니다.");

    private final String message;
}
