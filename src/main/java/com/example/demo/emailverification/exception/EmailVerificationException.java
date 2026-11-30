package com.example.demo.emailverification.exception;

import com.example.demo.global.exception.BusinessException;

public class EmailVerificationException extends BusinessException {

    public EmailVerificationException(EmailVerificationErrorCode errorCode) {
        super(errorCode);
    }
}
