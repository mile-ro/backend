package com.example.demo.delivery.exception;

import com.example.demo.global.exception.BusinessException;

public class DeliveryException extends BusinessException {

    public DeliveryException(DeliveryErrorCode errorCode) {
        super(errorCode);
    }
}
