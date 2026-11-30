package com.example.demo.letterevent.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum LetterEventErrorCode implements ErrorCode {
    USER_REQUIRED("사용자 없이는 이벤트를 기록할 수 없습니다."),
    EVENT_REQUIRED("이벤트 종류 없이는 이벤트를 기록할 수 없습니다."),
    CREATED_AT_REQUIRED("발생 시각 없이는 이벤트를 기록할 수 없습니다."),
    UNKNOWN_EVENT("정의되지 않은 이벤트 종류입니다.");

    private final String message;
}
