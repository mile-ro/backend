package com.example.demo.milemap.controller;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 진짜 DB·진짜 세션으로 같은 주소를 친구와 주인이 열어 본다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MileMapViewFlowTest {

    @Autowired MockMvcTester mvc;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired JdbcTemplate jdbc;

    private MileMap map;
    private String uri;

    @BeforeEach
    void setUp() {
        Instant now = Instant.now();
        User hyeji = users.save(User.create(null, null, now));
        map = mileMaps.save(MileMap.create(hyeji, MileMapKind.PERSONAL, "혜지", "11440",
                OpaqueTokens.hash("manage"), now.plusSeconds(86_400), now));
        uri = "/api/milemaps/" + map.getPublicId();
    }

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
    void 인스타에서_처음_들어온_친구는_쿠키_없이도_마일맵을_본다() {
        assertThat(mvc.get().uri(uri).exchange()).hasStatus(200).bodyJson().isLenientlyEqualTo("""
                {"name":"혜지","status":"COLLECTING","letterCount":0,"isOwner":false,"shareUrl":null,"pins":[]}""");
    }

    @Test
    void 세션만_있는_친구도_주인이_아니다() {
        String friend = cookieOf(mvc.post().uri("/api/sessions").exchange());

        assertThat(mvc.get().uri(uri).cookie(new Cookie(SessionCookies.NAME, friend)).exchange())
                .hasStatus(200).bodyJson().extractingPath("$.isOwner").isEqualTo(false);
    }

    @Test
    void 관리_링크로_되찾은_혜지는_같은_주소에서_주인_화면과_공유_링크를_받는다() {
        String owner = cookieOf(mvc.post().uri("/api/milemaps/sessions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"manage\"}").exchange());

        assertThat(mvc.get().uri(uri).cookie(new Cookie(SessionCookies.NAME, owner)).exchange())
                .hasStatus(200).bodyJson().isLenientlyEqualTo("""
                        {"isOwner":true,"shareUrl":"https://milero.kr/c/%s"}""".formatted(map.getPublicId()));
    }

    @Test
    void 폰에서_관리_링크를_새로_받으면_노트북은_401이_아니라_친구_화면으로_바뀐다() {
        String phone = recover();
        String laptop = recover();
        assertThat(get(laptop)).bodyJson().extractingPath("$.isOwner").isEqualTo(true);

        assertThat(mvc.post().uri(uri + "/manage-link").cookie(new Cookie(SessionCookies.NAME, phone)).exchange())
                .hasStatus(201);

        assertThat(get(laptop)).hasStatus(200).bodyJson().isLenientlyEqualTo("{\"isOwner\":false,\"shareUrl\":null}");
        assertThat(get(phone)).bodyJson().extractingPath("$.isOwner").isEqualTo(true);
    }

    @Test
    void 없는_마일맵이나_이상한_ID는_쿠키와_상관없이_404() {
        for (String id : new String[] {java.util.UUID.randomUUID().toString(), "not-a-uuid"}) {
            assertThat(mvc.get().uri("/api/milemaps/" + id).exchange()).hasStatus(404)
                    .bodyJson().extractingPath("$.code").isEqualTo("MAILBOX_NOT_FOUND");
        }
    }

    private String recover() {
        return cookieOf(mvc.post().uri("/api/milemaps/sessions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"manage\"}").exchange());
    }

    private MvcTestResult get(String cookie) {
        return mvc.get().uri(uri).cookie(new Cookie(SessionCookies.NAME, cookie)).exchange();
    }

    @Test
    void 쿠키가_엉터리여도_401이_아니라_친구_화면이다() {
        assertThat(mvc.get().uri(uri).cookie(new Cookie(SessionCookies.NAME, "garbage")).exchange())
                .hasStatus(200).bodyJson().extractingPath("$.isOwner").isEqualTo(false);
    }
}
