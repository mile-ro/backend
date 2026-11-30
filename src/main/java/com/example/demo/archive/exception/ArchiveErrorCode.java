package com.example.demo.archive.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ArchiveErrorCode implements ErrorCode {
    USER_REQUIRED("사용자 없이는 보관함에 편지를 담을 수 없습니다."),
    LETTER_REQUIRED("편지 없이는 보관함에 담을 수 없습니다."),
    LETTER_NOT_SEALED("봉인되지 않은 편지는 보관할 수 없습니다."),
    ARCHIVED_AT_REQUIRED("보관 시각 없이는 보관함에 담을 수 없습니다.");

    private final String message;
}
