package com.example.demo.letterevent.exception;

import com.example.demo.global.exception.BusinessException;

public class LetterEventException extends BusinessException {

    public LetterEventException(LetterEventErrorCode errorCode) {
        super(errorCode);
    }
}
