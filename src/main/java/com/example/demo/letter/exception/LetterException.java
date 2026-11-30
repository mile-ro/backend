package com.example.demo.letter.exception;

import com.example.demo.global.exception.BusinessException;

public class LetterException extends BusinessException {

    public LetterException(LetterErrorCode errorCode) {
        super(errorCode);
    }
}
