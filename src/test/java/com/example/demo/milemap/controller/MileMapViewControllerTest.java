package com.example.demo.milemap.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import com.example.demo.global.auth.LoginUserArgumentResolver;
import com.example.demo.global.config.WebConfig;
import com.example.demo.global.exception.GlobalExceptionHandler;
import com.example.demo.milemap.domain.MileMapStatus;
import com.example.demo.milemap.exception.MileMapErrorCode;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.service.MileMapViewService;
import com.example.demo.milemap.service.MileMapViewService.Pin;
import com.example.demo.milemap.service.MileMapViewService.View;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.session.service.SessionService;
import jakarta.servlet.http.Cookie;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 웹 계층만 띄워서 선택 인증과 응답 모양을 확인한다. 편지 고르기·상태 계산은 MileMapViewServiceDbTest. */
@WebMvcTest(MileMapViewController.class)
@Import({SessionCookies.class, LoginUserArgumentResolver.class, WebConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = "app.share-link.url-prefix=https://milero.kr/c/")
class MileMapViewControllerTest {

    private static final UUID MAP = UUID.fromString("3f2a8c1e-0000-4000-8000-000000000001");
    private static final String URI = "/api/milemaps/" + MAP;
    private static final OffsetDateTime DEPARTED = OffsetDateTime.parse("2026-12-03T21:10:00+09:00");

    @Autowired MockMvcTester mvc;
    @MockitoBean SessionService sessionService;
    @MockitoBean MileMapViewService viewService;

    @BeforeEach
    void sessions() {
        given(sessionService.authenticate("owner")).willReturn(42L);
        given(sessionService.authenticate("expired")).willThrow(new SessionException(SessionErrorCode.NO_SESSION));
    }

    private static View view(boolean isOwner) {
        Pin pin = new Pin(isOwner ? 12L : null, "커비", "SOCK", null, "26350", DEPARTED, null, null, null);
        return new View(MAP, "혜지", MileMapStatus.COLLECTING, 1, "11440", List.of(pin), isOwner, 1);
    }

    private MvcTestResult get(String cookie) {
        var req = mvc.get().uri(URI);
        if (cookie != null) req = req.cookie(new Cookie(SessionCookies.NAME, cookie));
        return req.exchange();
    }

    @Test
    void 주인이면_명세의_모든_칸과_공유_링크를_준다() {
        given(viewService.view(MAP.toString(), 42L)).willReturn(view(true));

        MvcTestResult result = get("owner");

        assertThat(result).hasStatus(200).bodyJson().isStrictlyEqualTo("""
                {"milemapId":"%s","name":"혜지","status":"COLLECTING","letterCount":1,"ownerSigunguCode":"11440",
                 "pins":[{"letterId":12,"senderNickname":"커비","envelopeDesign":"SOCK","envelopeImageUrl":null,
                          "departureSigunguCode":"26350","departedAt":"2026-12-03T21:10:00+09:00",
                          "arrivedAt":null,"openedAt":null,"characterFaceUrl":null}],
                 "isOwner":true,"shareUrl":"https://milero.kr/c/%s","unlockScore":1}""".formatted(MAP, MAP));
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, "no-store");
    }

    @Test
    void 쿠키가_없어도_401이_아니라_친구_화면이고_공유_링크는_없다() {
        given(viewService.view(eq(MAP.toString()), isNull())).willReturn(view(false));

        assertThat(get(null)).hasStatus(200).bodyJson().isLenientlyEqualTo("""
                {"isOwner":false,"shareUrl":null,"pins":[{"letterId":null}]}""");
        verify(viewService).view(eq(MAP.toString()), isNull());
    }

    @Test
    void 쿠키가_만료됐어도_401이_아니라_친구로_본다() {
        given(viewService.view(eq(MAP.toString()), isNull())).willReturn(view(false));

        assertThat(get("expired")).hasStatus(200).bodyJson().extractingPath("$.isOwner").isEqualTo(false);
    }

    @Test
    void 없는_마일맵이면_404() {
        given(viewService.view(any(), any())).willThrow(new MileMapException(MileMapErrorCode.MAILBOX_NOT_FOUND));

        assertThat(get(null)).hasStatus(404).bodyJson().extractingPath("$.code").isEqualTo("MAILBOX_NOT_FOUND");
    }
}
