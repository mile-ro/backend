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
@SpringBootTest(properties = {"app.rate-limit.enabled=true", "app.rate-limit.writes-per-minute=3", "app.rate-limit.autosave-per-minute=5"})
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

    /** 요청을 실제로 보내고 상태 코드만 돌려준다. 429가 아닌지 숫자로 비교하려고 쓴다. */
    private static int status(MockMvcTester.MockMvcRequestBuilder request) {
        return request.exchange().getResponse().getStatus();
    }

    @Test
    void 자동_저장은_별도_한도를_넘으면_429() {
        for (int i = 0; i < 5; i++) {
            assertThat(status(mvc.patch().uri("/api/letters/1").header("X-Forwarded-For", "203.0.113.10"))).isNotEqualTo(429);
        }

        var blocked = assertThat(mvc.patch().uri("/api/letters/1").header("X-Forwarded-For", "203.0.113.10"));
        blocked.hasStatus(429).hasHeader("Retry-After", "30");
        blocked.bodyJson().extractingPath("$.code").isEqualTo("TOO_MANY_REQUESTS");
    }

    @Test
    void 자동_저장은_일반_쓰기_한도를_쓰지_않는다() {
        for (int i = 0; i < 5; i++) {
            assertThat(status(mvc.patch().uri("/api/letters/1").header("X-Forwarded-For", "203.0.113.11"))).isNotEqualTo(429);
        }
        for (int i = 0; i < 3; i++) {
            assertThat(mvc.post().uri("/api/rate-limit-test").header("X-Forwarded-For", "203.0.113.11")).hasStatus(404);
        }
        assertThat(mvc.post().uri("/api/rate-limit-test").header("X-Forwarded-For", "203.0.113.11")).hasStatus(429);
    }

    @Test
    void 일반_쓰기가_한도를_넘어도_자동_저장은_막지_않는다() {
        for (int i = 0; i < 3; i++) {
            assertThat(mvc.post().uri("/api/rate-limit-test").header("X-Forwarded-For", "203.0.113.12")).hasStatus(404);
        }
        assertThat(mvc.post().uri("/api/rate-limit-test").header("X-Forwarded-For", "203.0.113.12")).hasStatus(429);

        assertThat(status(mvc.patch().uri("/api/letters/1").header("X-Forwarded-For", "203.0.113.12"))).isNotEqualTo(429);
    }

    @Test
    void 자동_저장이_아닌_PATCH는_일반_한도를_따른다() {
        for (int i = 0; i < 3; i++) {
            assertThat(status(mvc.patch().uri("/api/letters/1/seal").header("X-Forwarded-For", "203.0.113.13"))).isNotEqualTo(429);
        }
        assertThat(mvc.patch().uri("/api/letters/1/seal").header("X-Forwarded-For", "203.0.113.13")).hasStatus(429);
    }

    @Test
    void 숫자가_아닌_PATCH_경로는_일반_한도를_따른다() {
        for (int i = 0; i < 3; i++) {
            assertThat(status(mvc.patch().uri("/api/letters/abc").header("X-Forwarded-For", "203.0.113.14"))).isNotEqualTo(429);
        }
        assertThat(mvc.patch().uri("/api/letters/abc").header("X-Forwarded-For", "203.0.113.14")).hasStatus(429);
    }
}
