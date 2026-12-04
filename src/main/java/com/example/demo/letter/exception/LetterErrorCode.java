package com.example.demo.letter.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum LetterErrorCode implements ErrorCode {
    SENDER_REQUIRED("보낸 사람은 필수입니다."),
    NICKNAME_REQUIRED("닉네임은 필수입니다."),
    NICKNAME_TOO_LONG("닉네임은 20자 이하여야 합니다."),
    HANMADI_REQUIRED("한마디는 필수입니다."),
    HANMADI_TOO_LONG("한마디는 100자 이하여야 합니다."),
    INVALID_SIGUNGU_CODE("시군구 코드는 5자리 숫자여야 합니다."),
    CREATED_AT_REQUIRED("생성 시각은 필수입니다."),
    ALREADY_SEALED("이미 봉인된 편지입니다."),
    SHARE_TOKEN_HASH_REQUIRED("공유 토큰 해시는 필수입니다."),
    INVALID_SHARE_TOKEN_HASH("공유 토큰 해시는 64자리 hex여야 합니다."),
    SEALED_AT_REQUIRED("봉인 시각은 필수입니다."),
    MILEMAP_REQUIRED("마일맵은 필수입니다.");

    private final String message;
}
