package com.example.demo.admin;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * /api/admin/** 를 HTTP Basic(admin / ADMIN_PASSWORD)으로 막는다. 비밀번호가 비어 있으면 관리자 화면은 404로 없는 것처럼 둔다.
 * Caddy가 /api/* 만 백엔드로 보내서 관리자 주소도 /api 아래에 둔다.
 * Basic 인증은 다른 사이트의 폼 POST에도 브라우저가 붙여 보내므로, POST는 Origin이 이 사이트일 때만 받는다(CSRF 차단).
 */
@Component
public class AdminAuthFilter extends OncePerRequestFilter {

    static final String PREFIX = "/api/admin";

    private final byte[] expected;

    public AdminAuthFilter(@Value("${app.admin.password:}") String password) {
        this.expected = password.isBlank() ? null
                : ("Basic " + Base64.getEncoder().encodeToString(("admin:" + password).getBytes(StandardCharsets.UTF_8)))
                        .getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !(uri.equals(PREFIX) || uri.startsWith(PREFIX + "/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if (expected == null) {
            res.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String auth = req.getHeader("Authorization");
        if (auth == null || !MessageDigest.isEqual(expected, auth.getBytes(StandardCharsets.UTF_8))) {
            res.setHeader("WWW-Authenticate", "Basic realm=\"milero-admin\", charset=\"UTF-8\"");
            res.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        if (!"GET".equals(req.getMethod()) && !sameOrigin(req)) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        chain.doFilter(req, res);
    }

    private static boolean sameOrigin(HttpServletRequest req) {
        String origin = req.getHeader("Origin");
        String host = req.getHeader("Host");
        if (origin == null || host == null) return false;
        try {
            return host.equalsIgnoreCase(URI.create(origin).getAuthority());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
