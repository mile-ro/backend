package com.example.demo.archive.exception;

import com.example.demo.global.exception.BusinessException;

public class ArchiveException extends BusinessException {

    public ArchiveException(ArchiveErrorCode errorCode) {
        super(errorCode);
    }
}
