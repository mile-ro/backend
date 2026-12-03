package com.example.demo.session.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;

import com.example.demo.global.auth.LoginUser;
import com.example.demo.global.auth.LoginUserArgumentResolver;
import com.example.demo.global.config.WebConfig;
import com.example.demo.global.exception.GlobalExceptionHandler;
import com.example.demo.letter.exception.LetterErrorCode;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.session.service.IssuedSession;
import com.example.demo.session.service.SessionService;
import com.example.demo.session.service.SessionStart;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 웹 계층만 띄워서(DB 없음) 상태 코드·쿠키 속성·@LoginUser·에러 응답을 확인한다. */
@WebMvcTest(SessionController.class)
@Import({SessionCookies.class, LoginUserArgumentResolver.class, WebConfig.class, GlobalExceptionHandler.class,
        SessionControllerTest.WhoAmIController.class})
class SessionControllerTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private SessionService sessionService;

    @Test
    void 쿠키가_없으면_201과_보안_속성이_붙은_세션_쿠키를_준다() {
        IssuedSession issued = new IssuedSession(1L, "raw-token", Instant.parse("2027-03-02T00:00:00Z"));
        given(sessionService.start(isNull())).willReturn(new SessionStart(1L, true, issued));

        MvcTestResult result = mvc.post().uri("/api/sessions").exchange();

        assertThat(result).hasStatus(201);
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .startsWith(SessionCookies.NAME + "=raw-token")
                .contains("HttpOnly", "Secure", "SameSite=Lax", "Path=/", "Max-Age=7776000"); // 90일
    }

    @Test
    void 유효한_쿠키가_있으면_200이고_쿠키를_다시_심지_않는다() {
        given(sessionService.start("old-token")).willReturn(new SessionStart(1L, false, null));

        MvcTestResult result = mvc.post().uri("/api/sessions")
                .cookie(new Cookie(SessionCookies.NAME, "old-token"))
                .exchange();

        assertThat(result).hasStatus(200);
        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
    }

    @Test
    void LoginUser는_쿠키의_사용자_번호를_넣어_준다() {
        given(sessionService.authenticate("good-token")).willReturn(42L);

        MvcTestResult result = mvc.get().uri("/test/me")
                .cookie(new Cookie(SessionCookies.NAME, "good-token"))
                .exchange();

        assertThat(result).hasStatus(200).bodyText().isEqualTo("42");
    }

    @Test
    void 세션이_없으면_401과_NO_SESSION() {
        given(sessionService.authenticate(any())).willThrow(new SessionException(SessionErrorCode.NO_SESSION));

        MvcTestResult result = mvc.get().uri("/test/me").exchange();

        assertThat(result).hasStatus(401).bodyJson()
                .extractingPath("$.code").isEqualTo("NO_SESSION");
    }

    @Test
    void 따로_정하지_않은_업무_에러는_400과_코드를_준다() {
        MvcTestResult result = mvc.get().uri("/test/letter-error").exchange();

        assertThat(result).hasStatus(400).bodyJson()
                .extractingPath("$.code").isEqualTo("NICKNAME_REQUIRED");
    }

    @Test
    void 세션_내부_검증_에러는_서버_잘못이라_500이다() {
        MvcTestResult result = mvc.get().uri("/test/session-error").exchange();

        assertThat(result).hasStatus(500).bodyJson()
                .extractingPath("$.code").isEqualTo("INTERNAL_ERROR");
    }

    @Test
    void 없는_주소면_404와_NOT_FOUND() {
        MvcTestResult result = mvc.get().uri("/api/no-such-path").exchange();

        assertThat(result).hasStatus(404).bodyJson()
                .extractingPath("$.code").isEqualTo("NOT_FOUND");
    }

    /** @LoginUser를 쓰는 실제 API가 아직 없어서 테스트 전용으로 만든 컨트롤러. */
    @RestController
    static class WhoAmIController {

        @GetMapping("/test/me")
        String me(@LoginUser Long userId) {
            return String.valueOf(userId);
        }

        @GetMapping("/test/letter-error")
        void letterError() {
            throw new LetterException(LetterErrorCode.NICKNAME_REQUIRED);
        }

        @GetMapping("/test/session-error")
        void sessionError() {
            throw new SessionException(SessionErrorCode.ALREADY_REVOKED);
        }
    }
}
