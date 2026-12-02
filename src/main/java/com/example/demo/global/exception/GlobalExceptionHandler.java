package com.example.demo.global.exception;

import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * BusinessException을 HTTP 응답으로 바꾼다. 이게 없으면 모든 BusinessException이 500으로 나간다.
 * 상태 코드 기본값은 400. 도메인별로 다른 상태가 필요하면 아래처럼 더 구체적인 핸들러를 추가한다.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 세션이 없거나 만료면 401: 프론트는 POST /api/sessions로 다시 시작하면 된다. */
    @ExceptionHandler(SessionException.class)
    public ResponseEntity<ErrorResponse> handleSession(SessionException e) {
        HttpStatus status = e.getErrorCode() == SessionErrorCode.NO_SESSION
                ? HttpStatus.UNAUTHORIZED
                : HttpStatus.INTERNAL_SERVER_ERROR; // 나머지 세션 오류는 엔티티 검증 실패 = 서버 버그
        return ResponseEntity.status(status).body(ErrorResponse.of(e.getErrorCode()));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException e) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(e.getErrorCode()));
    }
}
