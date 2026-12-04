package com.example.demo.milemap.exception;

import com.example.demo.global.exception.BusinessException;

public class MileMapException extends BusinessException {

    public MileMapException(MileMapErrorCode errorCode) {
        super(errorCode);
    }
}
