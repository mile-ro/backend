package com.example.demo.session.controller;

import com.example.demo.session.service.IssuedSession;
import com.example.demo.session.service.SessionService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/**
 * 세션 쿠키를 읽고 만드는 곳을 한 군데로 모은다 (컨트롤러·리졸버·관리 링크가 같은 규칙을 쓰도록).
 */
@Component
public class SessionCookies {

    public static final String NAME = "session";

    private final boolean secure;

    /** 운영은 HTTPS라 true. 로컬에서 http로 띄울 때만 false로 끈다 (localhost는 브라우저가 Secure도 허용). */
    public SessionCookies(@Value("${session.cookie-secure:true}") boolean secure) {
        this.secure = secure;
    }

    public String read(HttpServletRequest request) {
        Cookie cookie = WebUtils.getCookie(request, NAME);
        return cookie == null ? null : cookie.getValue();
    }

    /**
     * HttpOnly: 프론트 JS가 못 읽게 해서 XSS로 토큰이 새는 걸 막는다.
     * SameSite=Lax: 다른 사이트에서 몰래 보내는 POST에는 쿠키가 안 붙는다(CSRF 완화). 링크 타고 들어오는 GET은 붙는다.
     * Max-Age: DB 세션 기간과 맞춘다. 없으면 브라우저를 닫을 때 쿠키가 사라진다.
     */
    public ResponseCookie create(IssuedSession issued) {
        return ResponseCookie.from(NAME, issued.rawToken())
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path("/")
                .maxAge(SessionService.SESSION_TTL)
                .build();
    }
}
