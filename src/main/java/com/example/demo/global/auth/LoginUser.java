package com.example.demo.global.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 컨트롤러 파라미터에 붙이면 세션 쿠키로 찾은 현재 사용자 번호(Long)가 들어온다.
 * 세션이 없거나 만료면 401 NO_SESSION.
 * {@code required = false}면 401 대신 null이 들어온다(쿠키 없이도 보는 API용, 예: 마일맵 보기).
 *
 * <pre>
 * {@code @PostMapping("/api/letters")
 * public ResponseEntity<?> create(@LoginUser Long userId, ...) { ... }}
 * </pre>
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface LoginUser {

    /** false면 세션이 없거나 만료일 때 401 대신 null을 넣는다. */
    boolean required() default true;
}
