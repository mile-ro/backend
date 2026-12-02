package com.example.demo.global.exception;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class GlobalExceptionHandler {

    // ponytail: 모든 도메인 오류를 400으로 통일. 404/409 등 구분이 필요해지면 ErrorCode에 status를 추가.
    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Map<String, String>> handle(BusinessException e) {
        return ResponseEntity.badRequest()
                .body(Map.of("code", e.getErrorCode().name(), "message", e.getMessage()));
    }
}
