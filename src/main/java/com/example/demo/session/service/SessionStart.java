package com.example.demo.session.service;

/**
 * POST /api/sessions 결과.
 * created면 새 쿠키를 심어야 하고(issued 있음, 201), 아니면 기존 쿠키를 그대로 쓴다(issued 없음, 200).
 */
public record SessionStart(Long userId, boolean created, IssuedSession issued) {

    static SessionStart created(IssuedSession issued) {
        return new SessionStart(issued.userId(), true, issued);
    }

    static SessionStart reused(Long userId) {
        return new SessionStart(userId, false, null);
    }
}
