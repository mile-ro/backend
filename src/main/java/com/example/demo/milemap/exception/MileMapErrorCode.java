package com.example.demo.milemap.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum MileMapErrorCode implements ErrorCode {
    OWNER_REQUIRED("주인은 필수입니다."),
    KIND_REQUIRED("마일맵 종류는 필수입니다."),
    NAME_REQUIRED("이름은 필수입니다."),
    NAME_TOO_LONG("이름은 20자 이하여야 합니다."),
    INVALID_SIGUNGU_CODE("시군구 코드는 5자리 숫자여야 합니다."),
    INVALID_MANAGE_TOKEN_HASH("관리 토큰 해시는 64자리 hex여야 합니다."),
    OPENS_AT_REQUIRED("오픈 시각은 필수입니다."),
    CREATED_AT_REQUIRED("생성 시각은 필수입니다.");

    private final String message;
}
