package com.example.demo.session.service;

import java.time.Instant;

/**
 * 새로 발급한 세션. rawToken은 이 응답에서만 존재하고 DB에는 없다.
 * 컨트롤러가 rawToken을 HttpOnly 쿠키에 담고, expiresAt으로 쿠키 Max-Age를 맞춘다.
 */
public record IssuedSession(Long userId, String rawToken, Instant expiresAt) {
}
