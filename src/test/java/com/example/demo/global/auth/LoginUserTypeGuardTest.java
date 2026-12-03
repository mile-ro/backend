package com.example.demo.global.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;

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

/** @LoginUser를 Long이 아닌 타입에 붙여도 ?userId= 값이 현재 사용자로 쓰이지 않는지 확인한다. */
@WebMvcTest(SessionController.class)
@Import({SessionCookies.class, LoginUserArgumentResolver.class, WebConfig.class, GlobalExceptionHandler.class,
        LoginUserTypeGuardTest.GuardController.class})
class LoginUserTypeGuardTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private SessionService sessionService;

    @BeforeEach
    void setUp() {
        given(sessionService.authenticate("good-token")).willReturn(42L);
        given(sessionService.authenticate(isNull())).willThrow(new SessionException(SessionErrorCode.NO_SESSION));
    }

    @Test
    void Long이면_쿼리를_무시하고_세션의_사용자_번호를_받는다() {
        assertThat(getWithCookie("/guard/wrapper?userId=1")).hasStatus(200).bodyText().isEqualTo("42");
    }

    @Test
    void Long이면_쿠키_없이_쿼리만_보내도_401이다() {
        assertThat(mvc.get().uri("/guard/wrapper?userId=7").exchange()).hasStatus(401);
    }

    @Test
    void long이면_유효한_쿠키가_있어도_500으로_막는다() {
        assertBlocked(getWithCookie("/guard/primitive?userId=1"));
    }

    @Test
    void long이면_쿠키_없이_쿼리만_보내도_500으로_막는다() {
        assertBlocked(mvc.get().uri("/guard/primitive?userId=7").exchange());
    }

    @Test
    void String이면_쿼리만_보내도_500으로_막는다() {
        assertBlocked(mvc.get().uri("/guard/string?userId=7").exchange());
    }

    private MvcTestResult getWithCookie(String uri) {
        return mvc.get().uri(uri).cookie(new Cookie(SessionCookies.NAME, "good-token")).exchange();
    }

    private void assertBlocked(MvcTestResult result) {
        assertThat(result).hasStatus(500).bodyJson()
                .extractingPath("$.code").isEqualTo("INTERNAL_ERROR");
    }

    @RestController
    static class GuardController {

        @GetMapping("/guard/wrapper")
        String wrapper(@LoginUser Long userId) {
            return String.valueOf(userId);
        }

        @GetMapping("/guard/primitive")
        String primitive(@LoginUser long userId) {
            return String.valueOf(userId);
        }

        @GetMapping("/guard/string")
        String string(@LoginUser String userId) {
            return userId;
        }
    }
}
