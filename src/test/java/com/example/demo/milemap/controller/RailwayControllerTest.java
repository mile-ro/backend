package com.example.demo.milemap.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;

import com.example.demo.global.auth.LoginUserArgumentResolver;
import com.example.demo.global.config.WebConfig;
import com.example.demo.global.exception.GlobalExceptionHandler;
import com.example.demo.milemap.domain.Railway;
import com.example.demo.milemap.exception.MileMapErrorCode;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.service.RailwayService;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.session.service.SessionService;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 웹 계층만 띄워서 로그인 필요 여부, 상태 코드, 요청·응답 모양을 확인한다. */
@WebMvcTest(RailwayController.class)
@Import({SessionCookies.class, LoginUserArgumentResolver.class, WebConfig.class, GlobalExceptionHandler.class})
class RailwayControllerTest {

    private static final String URI = "/api/milemaps/3f2a8c1e-0000-4000-8000-000000000001/railway";
    private static final String BODY = """
            {"points":[[0.0,0.0],[1.0,0.0],[1.0,1.0],[0.0,1.0]]}""";

    @Autowired MockMvcTester mvc;
    @MockitoBean SessionService sessionService;
    @MockitoBean RailwayService railwayService;

    @BeforeEach
    void loggedIn() {
        given(sessionService.authenticate("good")).willReturn(42L);
        // 쿠키가 없을 때 진짜 SessionService가 하는 일(401 NO_SESSION)을 흉내 낸다
        given(sessionService.authenticate(isNull())).willThrow(new SessionException(SessionErrorCode.NO_SESSION));
    }

    @Test
    void 로그인하지_않으면_읽기도_쓰기도_401이다() {
        assertThat(mvc.get().uri(URI)).hasStatus(401);
        assertThat(mvc.put().uri(URI).contentType(MediaType.APPLICATION_JSON).content(BODY)).hasStatus(401);
    }

    @Test
    void 주인이_읽으면_저장된_배치를_200으로_준다() {
        given(railwayService.get(eq("3f2a8c1e-0000-4000-8000-000000000001"), eq(42L)))
                .willReturn(new Railway(List.of(List.of(0.0, 0.0), List.of(1.0, 0.0), List.of(1.0, 1.0), List.of(0.0, 1.0))));

        MvcTestResult result = mvc.get().uri(URI).cookie(new Cookie(SessionCookies.NAME, "good")).exchange();

        assertThat(result).hasStatus(200).bodyJson().isLenientlyEqualTo(BODY);
    }

    @Test
    void 주인이_저장하면_검증된_배치를_200으로_돌려준다() {
        given(railwayService.save(eq("3f2a8c1e-0000-4000-8000-000000000001"), eq(42L), any()))
                .willAnswer(i -> i.getArgument(2));

        MvcTestResult result = mvc.put().uri(URI).cookie(new Cookie(SessionCookies.NAME, "good"))
                .contentType(MediaType.APPLICATION_JSON).content(BODY).exchange();

        assertThat(result).hasStatus(200).bodyJson().isLenientlyEqualTo(BODY);
    }

    @Test
    void 잘못된_배치는_400과_RAILWAY_INVALID를_준다() {
        given(railwayService.save(any(), eq(42L), any()))
                .willThrow(new MileMapException(MileMapErrorCode.RAILWAY_INVALID));

        MvcTestResult result = mvc.put().uri(URI).cookie(new Cookie(SessionCookies.NAME, "good"))
                .contentType(MediaType.APPLICATION_JSON).content(BODY).exchange();

        assertThat(result).hasStatus(400).bodyJson().extractingPath("$.code").isEqualTo("RAILWAY_INVALID");
    }
}
