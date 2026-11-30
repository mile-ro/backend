package com.example.demo.session.exception;

import com.example.demo.global.exception.BusinessException;

public class SessionException extends BusinessException {

    public SessionException(SessionErrorCode errorCode) {
        super(errorCode);
    }
}
