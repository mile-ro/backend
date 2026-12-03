package com.example.demo.session;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.session.repository.SessionRepository;
import com.example.demo.session.service.SessionService;
import com.example.demo.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 컨트롤러부터 실제 DB(Postgres 컨테이너)까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SessionFlowTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SessionRepository sessionRepository;

    @Autowired
    private SessionService sessionService;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void tearDown() {
        sessionRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 받은_쿠키로_다시_부르면_200이고_사용자는_한_명이다() {
        MvcTestResult first = mvc.post().uri("/api/sessions").exchange();
        assertThat(first).hasStatus(201);
        Cookie cookie = first.getResponse().getCookie(SessionCookies.NAME);
        assertThat(cookie).isNotNull();

        MvcTestResult second = mvc.post().uri("/api/sessions").cookie(cookie).exchange();

        assertThat(second).hasStatus(200);
        assertThat(userRepository.count()).isEqualTo(1);
        assertThat(sessionRepository.count()).isEqualTo(1);
    }

    @Test
    void DB에는_쿠키_원본이_아니라_해시로_저장된다() {
        MvcTestResult result = mvc.post().uri("/api/sessions").exchange();
        String rawToken = result.getResponse().getCookie(SessionCookies.NAME).getValue();

        assertThat(sessionRepository.findByTokenHash(OpaqueTokens.hash(rawToken))).isPresent();
        assertThat(sessionRepository.findByTokenHash(rawToken)).isEmpty();
    }

    @Test
    void 모르는_쿠키로_부르면_새_사용자를_만든다() {
        MvcTestResult result = mvc.post().uri("/api/sessions")
                .cookie(new Cookie(SessionCookies.NAME, "unknown-token"))
                .exchange();

        assertThat(result).hasStatus(201);
        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void 받은_쿠키는_users에_저장된_사용자를_가리킨다() {
        Cookie cookie = startAndGetCookie();

        Long savedId = jdbc.queryForObject("SELECT user_id FROM users", Long.class);
        assertThat(savedId).isNotNull();
        assertThat(sessionService.authenticate(cookie.getValue())).isEqualTo(savedId);
    }

    @Test
    void 만료된_쿠키면_새_사용자와_새_쿠키를_준다() {
        Cookie old = startAndGetCookie();
        jdbc.update("UPDATE sessions SET expires_at = now() - interval '1 second'");

        assertStartsAsNewUser(old);
    }

    @Test
    void 강제_종료된_쿠키면_새_사용자와_새_쿠키를_준다() {
        Cookie old = startAndGetCookie();
        jdbc.update("UPDATE sessions SET revoked_at = now()");

        assertStartsAsNewUser(old);
    }

    private Cookie startAndGetCookie() {
        return mvc.post().uri("/api/sessions").exchange().getResponse().getCookie(SessionCookies.NAME);
    }

    private void assertStartsAsNewUser(Cookie old) {
        Long oldId = jdbc.queryForObject("SELECT user_id FROM users", Long.class);

        MvcTestResult result = mvc.post().uri("/api/sessions").cookie(old).exchange();

        assertThat(result).hasStatus(201);
        Cookie fresh = result.getResponse().getCookie(SessionCookies.NAME);
        assertThat(fresh).isNotNull();
        assertThat(sessionService.authenticate(fresh.getValue())).isNotEqualTo(oldId);
        assertThat(userRepository.count()).isEqualTo(2);
    }
}
