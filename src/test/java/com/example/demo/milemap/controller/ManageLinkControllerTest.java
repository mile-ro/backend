package com.example.demo.milemap.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.example.demo.global.auth.LoginUserArgumentResolver;
import com.example.demo.global.config.WebConfig;
import com.example.demo.global.exception.GlobalExceptionHandler;
import com.example.demo.milemap.exception.MileMapErrorCode;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.service.ManageLinkService;
import com.example.demo.milemap.service.RecoveredSession;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.session.service.IssuedSession;
import com.example.demo.session.service.SessionService;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 웹 계층만 띄워서 요청 검증, 쿠키, 상태 코드 매핑, 응답 모양을 확인한다. 서비스 동작은 ManageLinkServiceDbTest. */
@WebMvcTest(ManageLinkController.class)
@Import({SessionCookies.class, LoginUserArgumentResolver.class, WebConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = "app.manage-link.url-prefix=https://milero.kr/m/")
class ManageLinkControllerTest {

    private static final UUID MAP = UUID.fromString("3f2a8c1e-0000-4000-8000-000000000001");
    private static final String RECOVER = "/api/milemaps/sessions";
    private static final String REISSUE = "/api/milemaps/" + MAP + "/manage-link";

    @Autowired MockMvcTester mvc;
    @MockitoBean SessionService sessionService;
    @MockitoBean ManageLinkService manageLinkService;

    @BeforeEach
    void loggedIn() {
        given(sessionService.authenticate("good")).willReturn(42L);
        // 쿠키가 없을 때 진짜 SessionService가 하는 일(401 NO_SESSION)을 흉내 낸다
        given(sessionService.authenticate(isNull())).willThrow(new SessionException(SessionErrorCode.NO_SESSION));
    }

    private MvcTestResult recover(String body) {
        return mvc.post().uri(RECOVER).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult reissue(String uri) {
        return mvc.post().uri(uri).cookie(new Cookie(SessionCookies.NAME, "good")).exchange();
    }

    // ---- POST /api/milemaps/sessions ----

    @Test
    void 맞는_토큰이면_200과_마일맵_ID를_주고_주인_세션_쿠키를_심는다() {
        given(manageLinkService.recover("manage-raw"))
                .willReturn(new RecoveredSession(MAP, new IssuedSession(7L, "owner-session", Instant.now())));

        MvcTestResult result = recover("{\"token\":\"manage-raw\"}");

        assertThat(result).hasStatus(200).bodyJson().isLenientlyEqualTo("{\"milemapId\":\"" + MAP + "\"}");
        String cookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(cookie).startsWith(SessionCookies.NAME + "=owner-session")
                .contains("HttpOnly").contains("SameSite=Lax").contains("Path=/").contains("Max-Age=");
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
    }

    @Test
    void 쿠키가_없어도_되찾을_수_있다_쿠키를_잃은_주인이_쓰는_API라서() {
        given(manageLinkService.recover("manage-raw"))
                .willReturn(new RecoveredSession(MAP, new IssuedSession(7L, "owner-session", Instant.now())));

        assertThat(recover("{\"token\":\"manage-raw\"}")).hasStatus(200);
        verify(sessionService, never()).authenticate(any()); // 되찾기는 로그인 검사를 하지 않는다
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"token\":\"\"}", "{\"token\":\"   \"}", "{\"token\":null}", "{}"})
    void 토큰이_비었으면_400이고_서비스를_부르지_않는다(String body) {
        assertThat(recover(body)).hasStatus(400).bodyJson().extractingPath("$.code").isEqualTo("INVALID_REQUEST");
        verifyNoInteractions(manageLinkService);
    }

    @Test
    void 본문이_없거나_JSON이_아니면_400() {
        assertThat(mvc.post().uri(RECOVER).contentType(MediaType.APPLICATION_JSON).exchange()).hasStatus(400);
        assertThat(recover("token=abc")).hasStatus(400);
        verifyNoInteractions(manageLinkService);
    }

    @Test
    void 없는_토큰이나_옛_토큰이면_404_INVALID_MANAGE_TOKEN이고_쿠키는_안_준다() {
        given(manageLinkService.recover("old")).willThrow(new MileMapException(MileMapErrorCode.INVALID_MANAGE_TOKEN));

        MvcTestResult result = recover("{\"token\":\"old\"}");

        assertThat(result).hasStatus(404).bodyJson().extractingPath("$.code").isEqualTo("INVALID_MANAGE_TOKEN");
        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
    }

    // ---- POST /api/milemaps/{milemapId}/manage-link ----

    @Test
    void 새로_받으면_201과_새_링크를_주고_지금_세션_토큰을_서비스에_넘긴다() {
        given(manageLinkService.reissue(MAP, 42L, "good")).willReturn("new-raw");

        MvcTestResult result = reissue(REISSUE);

        assertThat(result).hasStatus(201).bodyJson()
                .isLenientlyEqualTo("{\"manageUrl\":\"https://milero.kr/m/new-raw\"}");
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull(); // 지금 세션은 그대로 쓴다
        verify(manageLinkService).reissue(MAP, 42L, "good");
    }

    @Test
    void 세션이_없으면_401이고_서비스를_부르지_않는다() {
        assertThat(mvc.post().uri(REISSUE).exchange()).hasStatus(401)
                .bodyJson().extractingPath("$.code").isEqualTo("NO_SESSION");
        verifyNoInteractions(manageLinkService);
    }

    @Test
    void 남의_마일맵이면_403_NOT_MAILBOX_OWNER() {
        given(manageLinkService.reissue(MAP, 42L, "good"))
                .willThrow(new MileMapException(MileMapErrorCode.NOT_MAILBOX_OWNER));

        assertThat(reissue(REISSUE)).hasStatus(403).bodyJson().extractingPath("$.code").isEqualTo("NOT_MAILBOX_OWNER");
    }

    @Test
    void 없는_마일맵이면_404_MAILBOX_NOT_FOUND() {
        given(manageLinkService.reissue(MAP, 42L, "good"))
                .willThrow(new MileMapException(MileMapErrorCode.MAILBOX_NOT_FOUND));

        assertThat(reissue(REISSUE)).hasStatus(404).bodyJson().extractingPath("$.code").isEqualTo("MAILBOX_NOT_FOUND");
    }

    @Test
    void 마일맵_ID가_UUID_모양이_아니어도_404_MAILBOX_NOT_FOUND이고_서비스를_부르지_않는다() {
        assertThat(reissue("/api/milemaps/not-a-uuid/manage-link")).hasStatus(404)
                .bodyJson().extractingPath("$.code").isEqualTo("MAILBOX_NOT_FOUND");
        verify(manageLinkService, never()).reissue(any(), any(), any());
    }

    @Test
    void 세션_검사가_ID_검사보다_먼저다_로그인_안_했으면_이상한_ID도_401() {
        assertThat(mvc.post().uri("/api/milemaps/not-a-uuid/manage-link").exchange()).hasStatus(401);
    }
}
