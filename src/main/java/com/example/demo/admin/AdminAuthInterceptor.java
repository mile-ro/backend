package com.example.demo.admin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 관리자 화면을 HTTP Basic(admin / ADMIN_PASSWORD)으로 막는다. 비밀번호가 비어 있으면 관리자 화면은 404로 없는 것처럼 둔다.
 * 주소 문자열이 아니라 「AdminController로 가는 요청인가」로 판단한다. 서블릿 필터는 원래 주소(/api/admin;x 같은 변형)를 보고
 * 스프링은 정리한 주소로 컨트롤러를 찾아서, 주소로 거르면 둘이 어긋나 인증을 건너뛸 수 있었다.
 * Basic 인증은 다른 사이트의 폼 POST에도 브라우저가 붙여 보내므로, POST는 Origin이 이 사이트일 때만 받는다(CSRF 차단).
 */
@Configuration
public class AdminAuthInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    private final byte[] expected;

    public AdminAuthInterceptor(@Value("${app.admin.password:}") String password) {
        this.expected = password.isBlank() ? null
                : ("Basic " + Base64.getEncoder().encodeToString(("admin:" + password).getBytes(StandardCharsets.UTF_8)))
                        .getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this); // 모든 주소에 걸고 preHandle에서 관리자 컨트롤러만 고른다
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws IOException {
        if (!(handler instanceof HandlerMethod m) || m.getBeanType() != AdminController.class) return true;
        if (expected == null) {
            res.sendError(HttpServletResponse.SC_NOT_FOUND);
            return false;
        }
        String auth = req.getHeader("Authorization");
        if (auth == null || !MessageDigest.isEqual(expected, auth.getBytes(StandardCharsets.UTF_8))) {
            res.setHeader("WWW-Authenticate", "Basic realm=\"milero-admin\", charset=\"UTF-8\"");
            res.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
        if (!"GET".equals(req.getMethod()) && !sameOrigin(req)) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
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
