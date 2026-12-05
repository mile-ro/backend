package com.example.demo.global.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.example.demo.global.config.WebConfig;
import com.example.demo.global.exception.GlobalExceptionHandler;
import com.example.demo.session.controller.SessionController;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.session.service.SessionService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** @LoginUser(required = false): 쿠키가 없거나 만료면 401 대신 null. 기본값(required)은 그대로 401. */
@WebMvcTest(SessionController.class)
@Import({SessionCookies.class, LoginUserArgumentResolver.class, WebConfig.class, GlobalExceptionHandler.class,
        LoginUserOptionalTest.OptionalController.class})
class LoginUserOptionalTest {

    @Autowired MockMvcTester mvc;
    @MockitoBean SessionService sessionService;

    @BeforeEach
    void setUp() {
        given(sessionService.authenticate("good")).willReturn(42L);
        given(sessionService.authenticate("expired")).willThrow(new SessionException(SessionErrorCode.NO_SESSION));
        given(sessionService.authenticate("broken")).willThrow(new SessionException(SessionErrorCode.INVALID_TOKEN_HASH));
    }

    private MvcTestResult get(String uri, String cookie) {
        var req = mvc.get().uri(uri);
        if (cookie != null) req = req.cookie(new Cookie(SessionCookies.NAME, cookie));
        return req.exchange();
    }

    @Test
    void 유효한_쿠키면_사용자_번호가_들어온다() {
        assertThat(get("/optional", "good")).hasStatus(200).bodyText().isEqualTo("42");
    }

    @Test
    void 쿠키가_없으면_DB를_보지_않고_null이다() {
        assertThat(get("/optional", null)).hasStatus(200).bodyText().isEqualTo("guest");
        verify(sessionService, never()).authenticate(any());
    }

    @Test
    void 만료되거나_끊긴_쿠키면_401이_아니라_null이다() {
        assertThat(get("/optional", "expired")).hasStatus(200).bodyText().isEqualTo("guest");
    }

    @Test
    void 세션_없음이_아닌_다른_오류는_삼키지_않는다() {
        // 나머지 세션 오류는 서버 버그라 GlobalExceptionHandler가 500으로 바꾼다. 친구 화면으로 덮어 숨기지 않는다.
        assertThat(get("/optional", "broken")).hasStatus(500)
                .bodyJson().extractingPath("$.code").isEqualTo("INTERNAL_ERROR");
    }

    @Test
    void 기본값은_그대로_필수라_만료된_쿠키면_401이다() {
        assertThat(get("/required", "expired")).hasStatus(401)
                .bodyJson().extractingPath("$.code").isEqualTo("NO_SESSION");
    }

    @Test
    void 선택이어도_쿼리로_사용자를_사칭할_수_없다() {
        assertThat(get("/optional?userId=7", null)).hasStatus(200).bodyText().isEqualTo("guest");
    }

    @RestController
    static class OptionalController {
        @GetMapping("/optional")
        String optional(@LoginUser(required = false) Long userId) {
            return userId == null ? "guest" : userId.toString();
        }

        @GetMapping("/required")
        String required(@LoginUser Long userId) {
            return userId.toString();
        }
    }
}
