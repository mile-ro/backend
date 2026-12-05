package com.example.demo.milemap.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;

import com.example.demo.global.auth.LoginUserArgumentResolver;
import com.example.demo.global.config.WebConfig;
import com.example.demo.global.exception.GlobalExceptionHandler;
import com.example.demo.milemap.exception.MileMapErrorCode;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.service.MileMapService;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.session.service.SessionService;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 웹 계층만: 요청 검증, 로그인 확인, 상태 코드 매핑, 응답 모양. 서비스 동작은 MileMapServiceDbTest. */
@WebMvcTest(MileMapController.class)
@Import({SessionCookies.class, LoginUserArgumentResolver.class, WebConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {"app.manage-link.url-prefix=https://milero.kr/m/",
        "app.share-link.url-prefix=https://milero.kr/c/"})
class MileMapControllerTest {

    private static final UUID MAP = UUID.fromString("3f2a8c1e-0000-4000-8000-000000000001");

    @Autowired MockMvcTester mvc;
    @MockitoBean SessionService sessionService;
    @MockitoBean MileMapService mileMapService;

    @BeforeEach
    void loggedIn() {
        given(sessionService.authenticate("good")).willReturn(42L);
        given(sessionService.authenticate(isNull())).willThrow(new SessionException(SessionErrorCode.NO_SESSION));
    }

    private MvcTestResult post(String body) {
        return mvc.post().uri("/api/milemaps").cookie(new Cookie(SessionCookies.NAME, "good"))
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    @Test
    void 만들면_201과_링크_두_개를_주고_캐시하지_않는다() {
        given(mileMapService.create(42L, "혜지", "11440")).willReturn(new MileMapService.Created(MAP, "혜지", "raw-token"));

        MvcTestResult result = post("{\"name\":\"혜지\",\"sigunguCode\":\"11440\"}");

        assertThat(result).hasStatus(201).bodyJson().isLenientlyEqualTo("""
                {"milemapId":"%s","name":"혜지","shareUrl":"https://milero.kr/c/%s",
                 "manageUrl":"https://milero.kr/m/raw-token","status":"COLLECTING","letterCount":0}""".formatted(MAP, MAP));
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
    }

    @Test
    void 이름이_비었거나_20자를_넘거나_코드가_없으면_400이고_서비스를_부르지_않는다() {
        for (String body : new String[] {"{\"name\":\"\",\"sigunguCode\":\"11440\"}",
                "{\"name\":\"" + "가".repeat(21) + "\",\"sigunguCode\":\"11440\"}",
                "{\"name\":\"a\\u0000b\",\"sigunguCode\":\"11440\"}", "{}"}) {
            assertThat(post(body)).hasStatus(400);
        }
        verifyNoInteractions(mileMapService);
    }

    @Test
    void 시군구_코드가_없으면_서비스까지_가서_INVALID_LOCATION이_된다() {
        willThrow(new MileMapException(MileMapErrorCode.INVALID_LOCATION)).given(mileMapService).create(42L, "혜지", null);

        assertThat(post("{\"name\":\"혜지\"}")).hasStatus(400).bodyJson().extractingPath("$.code").isEqualTo("INVALID_LOCATION");
    }

    @Test
    void 세션이_없으면_401() {
        MvcTestResult result = mvc.post().uri("/api/milemaps").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"혜지\",\"sigunguCode\":\"11440\"}").exchange();

        assertThat(result).hasStatus(401).bodyJson().extractingPath("$.code").isEqualTo("NO_SESSION");
        verifyNoInteractions(mileMapService);
    }

    @Test
    void 서비스_에러를_API_계약의_상태와_코드로_바꾼다() {
        record Case(MileMapErrorCode code, int status) {}
        for (Case c : new Case[] {new Case(MileMapErrorCode.INVALID_LOCATION, 400),
                new Case(MileMapErrorCode.SEASON_CLOSED, 403), new Case(MileMapErrorCode.MAILBOX_ALREADY_EXISTS, 409)}) {
            willThrow(new MileMapException(c.code())).given(mileMapService).create(any(), any(), any());

            assertThat(post("{\"name\":\"혜지\",\"sigunguCode\":\"11440\"}")).hasStatus(c.status())
                    .bodyJson().extractingPath("$.code").isEqualTo(c.code().name());
        }
    }
}
