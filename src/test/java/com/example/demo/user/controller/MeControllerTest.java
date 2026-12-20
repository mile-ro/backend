package com.example.demo.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.example.demo.global.auth.LoginUserArgumentResolver;
import com.example.demo.global.config.WebConfig;
import com.example.demo.global.exception.GlobalExceptionHandler;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.session.service.SessionService;
import com.example.demo.user.service.MeService;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 웹 계층만 띄워서 세션 검사와 응답 모양을 확인한다. 조회 규칙은 MeServiceDbTest. */
@WebMvcTest(MeController.class)
@Import({SessionCookies.class, LoginUserArgumentResolver.class, WebConfig.class, GlobalExceptionHandler.class})
class MeControllerTest {

    private static final UUID MAP = UUID.fromString("3f2a8c1e-0000-4000-8000-000000000001");

    @Autowired MockMvcTester mvc;
    @MockitoBean SessionService sessionService;
    @MockitoBean MeService meService;

    @BeforeEach
    void sessions() {
        given(sessionService.authenticate("good")).willReturn(42L);
        given(sessionService.authenticate(isNull())).willThrow(new SessionException(SessionErrorCode.NO_SESSION));
    }

    private MvcTestResult me() {
        return mvc.get().uri("/api/me").cookie(new Cookie(SessionCookies.NAME, "good")).exchange();
    }

    @Test
    void 마일맵이_있으면_명세의_네_칸을_모두_준다() {
        given(meService.me(42L)).willReturn(new MeService.Me(MAP, "혜지", true, null, false));

        MvcTestResult result = me();

        assertThat(result).hasStatus(200).bodyJson().isStrictlyEqualTo(
                "{\"milemapId\":\"" + MAP + "\",\"milemapName\":\"혜지\",\"hasMailbox\":true,\"draftLetterId\":null,\"emailVerified\":false}");
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
    }

    @Test
    void 마일맵이_없어도_칸을_빼지_않고_null로_준다() {
        given(meService.me(42L)).willReturn(new MeService.Me(null, null, false, null, true));

        assertThat(me()).hasStatus(200).bodyJson().isStrictlyEqualTo(
                "{\"milemapId\":null,\"milemapName\":null,\"hasMailbox\":false,\"draftLetterId\":null,\"emailVerified\":true}");
    }

    @Test
    void 세션이_없으면_401_NO_SESSION이고_조회하지_않는다() {
        assertThat(mvc.get().uri("/api/me").exchange()).hasStatus(401)
                .bodyJson().extractingPath("$.code").isEqualTo("NO_SESSION");
        verifyNoInteractions(meService);
    }

    @Test
    void 만료되거나_끊긴_세션도_401() {
        given(sessionService.authenticate("expired")).willThrow(new SessionException(SessionErrorCode.NO_SESSION));

        assertThat(mvc.get().uri("/api/me").cookie(new Cookie(SessionCookies.NAME, "expired")).exchange())
                .hasStatus(401);
        verifyNoInteractions(meService);
    }

    @Test
    void GET만_받는다() {
        assertThat(mvc.post().uri("/api/me").cookie(new Cookie(SessionCookies.NAME, "good")).exchange())
                .hasStatus(405);
    }
}
