package com.example.demo.photo.exception;

import com.example.demo.global.exception.BusinessException;

public class PhotoException extends BusinessException {

    public PhotoException(PhotoErrorCode errorCode) {
        super(errorCode);
    }
}
