package com.example.demo.sigungu.exception;

import com.example.demo.global.exception.BusinessException;

public class SigunguException extends BusinessException {

    public SigunguException(SigunguErrorCode errorCode) {
        super(errorCode);
    }
}
