package com.example.demo.global.ratelimit;

import com.example.demo.global.exception.CommonErrorCode;
import com.example.demo.global.exception.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * 쓰기 요청(POST · PUT · PATCH · DELETE /api/**)을 IP마다 1분에 N번으로 제한한다. 넘으면 429 TOO_MANY_REQUESTS.
 * 익명 세션 · 편지를 스크립트로 무한히 만들어 DB · KMS 비용 · 주인 화면을 망가뜨리는 걸 막는 최소 장치.
 * - 서버 메모리에만 센다(Redis 없음, 12/1 결정). 백엔드가 2개라 실제 한도는 최대 2배 → 넉넉한 안전망 용도
 * - 휴대폰은 통신사 NAT로 여러 사람이 IP 하나를 같이 쓸 수 있어서 한도를 넉넉히 둔다 (기본 120/분)
 * - IP는 Caddy가 넣는 X-Forwarded-For 첫 값. 백엔드는 밖에 열려 있지 않아 Caddy를 거친 요청만 온다
 * - 읽기(GET)와 편지 열기(POST /api/letters/{id}/open)는 막지 않는다. 12/25 0시에 모두 몰려 여는 걸 막으면 안 돼서.
 *   열기는 새 행을 만들지 않고, 남의 편지는 403에서 끝나서 KMS 복호화도 받는 사람 자기 편지에만 일어난다
 * - 자동 저장 PATCH는 별도 버킷(기본 300/분)으로 센다 (backend#70)
 */
@Component
public class WriteRateLimitFilter extends OncePerRequestFilter {

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final String LETTERS_PREFIX = "/api/letters/";
    private static final int MAX_TRACKED_IPS = 50_000; // 메모리 상한. 넘으면 지난 분 기록을 비운다

    private final boolean enabled;
    private final int limitPerMinute;
    private final int autosaveLimitPerMinute;
    private final Clock clock;
    private final ObjectMapper objectMapper;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Map<String, Window> autosaveWindows = new ConcurrentHashMap<>();

    public WriteRateLimitFilter(@Value("${app.rate-limit.enabled:true}") boolean enabled,
                                @Value("${app.rate-limit.writes-per-minute:120}") int limitPerMinute,
                                @Value("${app.rate-limit.autosave-per-minute:300}") int autosaveLimitPerMinute,
                                ObjectProvider<Clock> clock, ObjectMapper objectMapper) {
        this.enabled = enabled;
        this.limitPerMinute = limitPerMinute;
        this.autosaveLimitPerMinute = autosaveLimitPerMinute;
        this.clock = clock.getIfAvailable(Clock::systemUTC); // @WebMvcTest 조각에는 ClockConfig가 없어서
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !enabled || !WRITE_METHODS.contains(request.getMethod()) || !uri.startsWith("/api/") || isLetterOpen(uri);
    }

    private static boolean isLetterOpen(String uri) {
        return uri.startsWith(LETTERS_PREFIX) && uri.endsWith("/open");
    }

    /** PATCH /api/letters/{숫자} 만 자동 저장이다. 하위 경로나 숫자가 아닌 값은 일반 쓰기 한도를 따른다. */
    private static boolean isAutosave(HttpServletRequest request) {
        if (!"PATCH".equals(request.getMethod())) return false;
        String uri = request.getRequestURI();
        if (!uri.startsWith(LETTERS_PREFIX)) return false;
        String id = uri.substring(LETTERS_PREFIX.length());
        if (id.isEmpty()) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean autosave = isAutosave(request);
        Map<String, Window> counters = autosave ? autosaveWindows : windows;
        int limit = autosave ? autosaveLimitPerMinute : limitPerMinute;

        long minute = clock.millis() / 60_000;
        if (counters.size() > MAX_TRACKED_IPS) counters.values().removeIf(w -> w.minute < minute);

        Window w = counters.compute(clientIp(request), (ip, old) -> old == null || old.minute != minute ? new Window(minute) : old);
        if (w.count.incrementAndGet() > limit) {
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(60 - (clock.millis() / 1000) % 60));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            objectMapper.writeValue(response.getWriter(), ErrorResponse.of(CommonErrorCode.TOO_MANY_REQUESTS));
            return;
        }
        chain.doFilter(request, response);
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) return forwarded.split(",")[0].trim();
        return request.getRemoteAddr();
    }

    private static final class Window {
        final long minute;
        final AtomicInteger count = new AtomicInteger();

        Window(long minute) {
            this.minute = minute;
        }
    }
}
