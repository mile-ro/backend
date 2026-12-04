package com.example.demo.global.exception;

import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 컨트롤러에서 나는 에러를 모두 {code, message}로 바꾼다.
 * BusinessException의 상태 코드는 ErrorCode.status()를 따른다(기본 400).
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    /** 세션이 없거나 만료면 401: 프론트는 POST /api/sessions로 다시 시작하면 된다. */
    @ExceptionHandler(SessionException.class)
    public ResponseEntity<ErrorResponse> handleSession(SessionException e) {
        if (e.getErrorCode() != SessionErrorCode.NO_SESSION) {
            return handleUnexpected(e); // 나머지 세션 오류는 엔티티 검증 실패 = 서버 버그
        }
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ErrorResponse.of(e.getErrorCode()));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException e) {
        return ResponseEntity.status(e.getErrorCode().status()).body(ErrorResponse.of(e.getErrorCode()));
    }

    /** 예상 못 한 에러. 원인은 로그에만 남기고 응답에는 넣지 않는다 (SQL 같은 내부 정보가 새지 않게). */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        log.error("처리하지 못한 예외", e);
        return ResponseEntity.internalServerError().body(ErrorResponse.of(CommonErrorCode.INTERNAL_ERROR));
    }

    /** 잘못된 JSON, 빠진 값, 없는 주소처럼 스프링이 막은 요청. 상태 코드는 스프링이 정한 그대로 둔다. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) {
            log.error("처리하지 못한 예외", e);
        }
        return super.handleExceptionInternal(
                e, ErrorResponse.of(CommonErrorCode.from(status)), headers, status, request);
    }
}
