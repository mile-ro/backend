package com.example.demo.global.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** 쓰기 요청 한도. 한도를 3으로 낮추고 시각을 고정해서 분이 바뀌어 초기화되는 일 없이 확인한다. */
@SpringBootTest(properties = {"app.rate-limit.enabled=true", "app.rate-limit.writes-per-minute=3"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, WriteRateLimitFilterTest.FixedClock.class})
class WriteRateLimitFilterTest {

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-12-24T15:00:30Z"), ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvcTester mvc;

    @Test
    void 같은_IP의_쓰기는_한도를_넘으면_429이고_다른_IP와_읽기는_막지_않는다() {
        for (int i = 0; i < 3; i++) {
            assertThat(mvc.post().uri("/api/rate-limit-test").header("X-Forwarded-For", "203.0.113.1")).hasStatus(404);
        }

        var blocked = assertThat(mvc.post().uri("/api/rate-limit-test").header("X-Forwarded-For", "203.0.113.1"));
        blocked.hasStatus(429).hasHeader("Retry-After", "30");
        blocked.bodyJson().extractingPath("$.code").isEqualTo("TOO_MANY_REQUESTS");

        assertThat(mvc.post().uri("/api/rate-limit-test").header("X-Forwarded-For", "203.0.113.2")).hasStatus(404); // 다른 사람
        assertThat(mvc.get().uri("/api/rate-limit-test").header("X-Forwarded-For", "203.0.113.1")).hasStatus(404); // 읽기
        assertThat(mvc.post().uri("/api/letters/1/open").header("X-Forwarded-For", "203.0.113.1")).hasStatus(401); // 편지 열기 (0시 개봉)
        assertThat(mvc.post().uri("/actuator/health").header("X-Forwarded-For", "203.0.113.1")).hasStatus(405); // /api 밖은 세지 않는다 (health는 GET만)
    }
}
