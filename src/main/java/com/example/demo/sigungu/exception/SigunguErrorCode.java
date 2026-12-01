package com.example.demo.sigungu.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum SigunguErrorCode implements ErrorCode {
    UNKNOWN_SIGUNGU_CODE("존재하지 않는 시군구 코드입니다.");

    private final String message;
}
