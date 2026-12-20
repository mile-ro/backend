package com.example.demo.user.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 진짜 DB로 앱 첫 진입 흐름을 돌린다: 처음 온 사람 → 익명 세션 → 관리 링크로 돌아온 주인. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MeFlowTest {

    @Autowired MockMvcTester mvc;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired JdbcTemplate jdbc;

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM sessions");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    private String cookieOf(MvcTestResult result) {
        Cookie cookie = result.getResponse().getCookie(SessionCookies.NAME);
        assertThat(cookie).isNotNull();
        return cookie.getValue();
    }

    @Test
    void 쿠키_없이_오면_401이라_프론트는_처음_온_사람으로_본다() {
        assertThat(mvc.get().uri("/api/me").exchange()).hasStatus(401)
                .bodyJson().extractingPath("$.code").isEqualTo("NO_SESSION");
    }

    @Test
    void 세션만_만든_친구는_마일맵이_없다() {
        String friend = cookieOf(mvc.post().uri("/api/sessions").exchange());

        assertThat(mvc.get().uri("/api/me").cookie(new Cookie(SessionCookies.NAME, friend)).exchange())
                .hasStatus(200).bodyJson().isStrictlyEqualTo(
                        "{\"milemapId\":null,\"milemapName\":null,\"hasMailbox\":false,\"draftLetterId\":null,\"emailVerified\":false}");
    }

    @Test
    void 관리_링크로_돌아온_혜지는_내_마일맵_ID를_받는다() {
        Instant now = Instant.now();
        User hyeji = users.save(User.create(null, null, now));
        MileMap map = mileMaps.save(MileMap.create(hyeji, MileMapKind.PERSONAL, "혜지", "11440",
                OpaqueTokens.hash("manage"), now.plusSeconds(86_400), now));
        String owner = cookieOf(mvc.post().uri("/api/milemaps/sessions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"manage\"}").exchange());

        assertThat(mvc.get().uri("/api/me").cookie(new Cookie(SessionCookies.NAME, owner)).exchange())
                .hasStatus(200).bodyJson().isStrictlyEqualTo("{\"milemapId\":\"" + map.getPublicId()
                        + "\",\"milemapName\":\"혜지\",\"hasMailbox\":true,\"draftLetterId\":null,\"emailVerified\":false}");
    }
}
