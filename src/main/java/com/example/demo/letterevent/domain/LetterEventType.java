package com.example.demo.letterevent.domain;

import static com.example.demo.letterevent.exception.LetterEventErrorCode.UNKNOWN_EVENT;

import com.example.demo.letterevent.exception.LetterEventException;
import java.util.Arrays;

public enum LetterEventType {
    OPEN,
    SEAL,
    SHARE;

    /** 외부 입력(문자열)을 이벤트 종류로 바꾼다. 정의되지 않은 값은 거부한다. */
    public static LetterEventType from(String name) {
        if (name == null) throw new LetterEventException(UNKNOWN_EVENT);
        return Arrays.stream(values())
                .filter(type -> type.name().equalsIgnoreCase(name))
                .findFirst()
                .orElseThrow(() -> new LetterEventException(UNKNOWN_EVENT));
    }
}
