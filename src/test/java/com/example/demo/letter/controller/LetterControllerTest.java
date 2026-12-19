package com.example.demo.letter.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;

import com.example.demo.global.auth.LoginUserArgumentResolver;
import com.example.demo.global.config.WebConfig;
import com.example.demo.global.exception.GlobalExceptionHandler;
import com.example.demo.letter.exception.LetterErrorCode;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.letter.service.LetterOpenService;
import com.example.demo.letter.service.LetterService;
import com.example.demo.letter.service.LetterViewService;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 웹 계층만 띄워서 세션 검사, 상태 코드 매핑, 응답 모양을 확인한다. */
@WebMvcTest(LetterController.class)
@Import({SessionCookies.class, LoginUserArgumentResolver.class, WebConfig.class, GlobalExceptionHandler.class})
class LetterControllerTest {

    private static final String MAP = "3f2a8c1e-0000-4000-8000-000000000001";

    @Autowired MockMvcTester mvc;
    @MockitoBean SessionService sessionService;
    @MockitoBean LetterService letterService;
    @MockitoBean LetterOpenService letterOpenService;
    @MockitoBean LetterViewService letterViewService;

    @BeforeEach
    void loggedIn() {
        given(sessionService.authenticate("good")).willReturn(42L);
    }

    private MvcTestResult post(String uri, String body) {
        var req = mvc.post().uri(uri).cookie(new Cookie(SessionCookies.NAME, "good"));
        return (body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(body)).exchange();
    }

    @Test
    void 새_초안은_201과_닉네임을_준다() {
        given(letterService.createDraft(42L, MAP, "SOCK", null, "본문"))
                .willReturn(new LetterService.Draft(12L, "커비", true));

        MvcTestResult result = post("/api/letters",
                "{\"milemapId\":\"" + MAP + "\",\"envelopeDesign\":\"SOCK\",\"content\":\"본문\"}");

        assertThat(result).hasStatus(201).bodyJson().isLenientlyEqualTo("{\"letterId\":12,\"senderNickname\":\"커비\"}");
    }

    @Test
    void 쓰던_초안을_돌려줄_땐_200() {
        given(letterService.createDraft(42L, MAP, null, null, null))
                .willReturn(new LetterService.Draft(12L, "커비", false));

        assertThat(post("/api/letters", "{\"milemapId\":\"" + MAP + "\"}")).hasStatus(200);
    }

    @Test
    void 본문_없이_불러도_서비스까지_간다() {
        given(letterService.createDraft(42L, null, null, null, null))
                .willThrow(new LetterException(LetterErrorCode.DISTANCE_LETTER_CLOSED));

        assertThat(post("/api/letters", null)).hasStatus(403).bodyJson()
                .extractingPath("$.code").isEqualTo("DISTANCE_LETTER_CLOSED");
    }

    @Test
    void 업무_에러는_코드별_상태로_내려간다() {
        given(letterService.createDraft(any(), any(), any(), any(), any()))
                .willThrow(new LetterException(LetterErrorCode.MAILBOX_NOT_FOUND))
                .willThrow(new LetterException(LetterErrorCode.MAILBOX_CLOSED));

        assertThat(post("/api/letters", "{\"milemapId\":\"" + MAP + "\"}")).hasStatus(404);
        assertThat(post("/api/letters", "{\"milemapId\":\"" + MAP + "\"}")).hasStatus(409);
    }

    @Test
    void 주인이_자기_마일맵에_쓰면_403() {
        given(letterService.createDraft(any(), any(), any(), any(), any()))
                .willThrow(new LetterException(LetterErrorCode.MAILBOX_OWNER_CANNOT_WRITE));

        assertThat(post("/api/letters", "{\"milemapId\":\"" + MAP + "\"}")).hasStatus(403).bodyJson()
                .extractingPath("$.code").isEqualTo("MAILBOX_OWNER_CANNOT_WRITE");
    }

    @Test
    void 본문이_1000자를_넘으면_400() {
        assertThat(post("/api/letters", "{\"content\":\"" + "가".repeat(1001) + "\"}")).hasStatus(400);
    }

    @Test
    void 봉투_디자인이_30자를_넘으면_400() {
        given(letterService.createDraft(any(), any(), any(), any(), any()))
                .willReturn(new LetterService.Draft(12L, "커비", false));

        assertThat(post("/api/letters", "{\"envelopeDesign\":\"" + "a".repeat(31) + "\"}")).hasStatus(400);
        assertThat(post("/api/letters", "{\"envelopeDesign\":\"" + "a".repeat(30) + "\"}")).hasStatus(200);
    }

    @Test
    void 봉인된_편지는_409_없는_편지는_404() {
        given(letterService.rerollNickname(42L, 12L)).willThrow(new LetterException(LetterErrorCode.ALREADY_SEALED));
        given(letterService.rerollNickname(42L, 13L)).willThrow(new LetterException(LetterErrorCode.LETTER_NOT_FOUND));

        assertThat(post("/api/letters/12/nickname", null)).hasStatus(409);
        assertThat(post("/api/letters/13/nickname", null)).hasStatus(404);
    }

    @Test
    void 닉네임_다시_뽑기는_200과_새_닉네임() {
        given(letterService.rerollNickname(42L, 12L)).willReturn("아크");

        assertThat(post("/api/letters/12/nickname", null)).hasStatus(200).bodyJson()
                .isLenientlyEqualTo("{\"senderNickname\":\"아크\"}");
    }

    @Test
    void 남의_편지_닉네임은_403() {
        given(letterService.rerollNickname(42L, 12L)).willThrow(new LetterException(LetterErrorCode.NOT_LETTER_OWNER));

        assertThat(post("/api/letters/12/nickname", null)).hasStatus(403);
    }

    private MvcTestResult patch(String uri, String body) {
        var req = mvc.patch().uri(uri).cookie(new Cookie(SessionCookies.NAME, "good"));
        return (body == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(body)).exchange();
    }

    @Test
    void 임시_저장은_204이고_보낸_칸만_서비스로_넘긴다() {
        MvcTestResult result = patch("/api/letters/12", """
                {"content":"본문","photoLayout":{"x":0.1,"y":0.2,"scale":1},"envelopeDesign":"SOCK",
                 "envelopeDecoration":{"stickers":[]},"envelopeImageKey":"letters/12/envelope/a.png","sigunguCode":"11110",
                 "senderNickname":"산타할아버지"}""");

        assertThat(result).hasStatus(204);
        var captor = org.mockito.ArgumentCaptor.forClass(LetterService.Patch.class);
        org.mockito.Mockito.verify(letterService).saveDraft(org.mockito.ArgumentMatchers.eq(42L),
                org.mockito.ArgumentMatchers.eq(12L), captor.capture());
        LetterService.Patch p = captor.getValue();
        assertThat(p.content()).isEqualTo("본문");
        assertThat(p.envelopeDesign()).isEqualTo("SOCK");
        assertThat(p.envelopeImageKey()).isEqualTo("letters/12/envelope/a.png");
        assertThat(p.sigunguCode()).isEqualTo("11110");
        assertThat(p.senderNickname()).isEqualTo("산타할아버지");
        assertThat(p.photoLayout().get("scale").asInt()).isEqualTo(1);
    }

    @Test
    void 일부_칸만_보내면_나머지는_null이고_JSON_null도_안_보낸_것으로_본다() {
        assertThat(patch("/api/letters/12", "{\"content\":\"본문\",\"envelopeDecoration\":null}")).hasStatus(204);

        var captor = org.mockito.ArgumentCaptor.forClass(LetterService.Patch.class);
        org.mockito.Mockito.verify(letterService).saveDraft(org.mockito.ArgumentMatchers.eq(42L),
                org.mockito.ArgumentMatchers.eq(12L), captor.capture());
        assertThat(captor.getValue()).isEqualTo(new LetterService.Patch("본문", null, null, null, null, null));
    }

    @Test
    void 본문_없는_PATCH도_204() {
        assertThat(patch("/api/letters/12", null)).hasStatus(204);
    }

    @Test
    void 임시_저장_에러는_명세의_상태와_코드로_내려간다() {
        record Case(Long id, LetterErrorCode code, int status) {}
        for (Case c : new Case[] {new Case(1L, LetterErrorCode.CONTENT_TOO_LONG, 400), new Case(2L, LetterErrorCode.INVALID_REGION, 400),
                new Case(3L, LetterErrorCode.INVALID_ENVELOPE, 400), new Case(4L, LetterErrorCode.NOT_LETTER_OWNER, 403),
                new Case(5L, LetterErrorCode.LETTER_NOT_FOUND, 404), new Case(6L, LetterErrorCode.ALREADY_SEALED, 409)}) {
            org.mockito.BDDMockito.willThrow(new LetterException(c.code())).given(letterService)
                    .saveDraft(org.mockito.ArgumentMatchers.eq(42L), org.mockito.ArgumentMatchers.eq(c.id()), any());

            assertThat(patch("/api/letters/" + c.id(), "{}")).hasStatus(c.status())
                    .bodyJson().extractingPath("$.code").isEqualTo(c.code().name());
        }
    }

    @Test
    void 두_API_모두_세션이_없으면_401() {
        given(sessionService.authenticate(isNull())).willThrow(new SessionException(SessionErrorCode.NO_SESSION));

        assertThat(mvc.post().uri("/api/letters").exchange()).hasStatus(401);
        assertThat(mvc.post().uri("/api/letters/12/nickname").exchange()).hasStatus(401);
        assertThat(mvc.patch().uri("/api/letters/12").exchange()).hasStatus(401);
    }

    @Test
    void 세션이_없으면_잘못된_본문보다_401이_먼저다() {
        given(sessionService.authenticate(isNull())).willThrow(new SessionException(SessionErrorCode.NO_SESSION));

        assertThat(mvc.post().uri("/api/letters").contentType(MediaType.APPLICATION_JSON).content("{깨진").exchange()).hasStatus(401);
        assertThat(mvc.post().uri("/api/letters").contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"" + "가".repeat(1001) + "\"}").exchange()).hasStatus(401);
        assertThat(mvc.patch().uri("/api/letters/12").contentType(MediaType.APPLICATION_JSON).content("{깨진").exchange()).hasStatus(401);
    }

    @Test
    void 편지_열기는_200으로_본문을_준다() {
        given(letterOpenService.open(42L, 12L)).willReturn(new LetterOpenService.Opened("커비", "혜지", "SOCK", null, null,
                "본문", null, null, "11110", "11440", null, null, null));

        assertThat(post("/api/letters/12/open", null)).hasStatus(200).bodyJson().isLenientlyEqualTo(
                "{\"senderNickname\":\"커비\",\"recipientName\":\"혜지\",\"content\":\"본문\",\"hanmadi\":null,\"photo\":null}");
    }

    @Test
    void 도착_전이면_409_NOT_YET_ARRIVED() {
        given(letterOpenService.open(42L, 12L)).willThrow(new LetterException(LetterErrorCode.NOT_YET_ARRIVED));

        assertThat(post("/api/letters/12/open", null)).hasStatus(409).bodyJson().extractingPath("$.code").isEqualTo("NOT_YET_ARRIVED");
    }

    @Test
    void 받는_사람이_아니면_403_NOT_RECIPIENT() {
        given(letterOpenService.open(42L, 12L)).willThrow(new LetterException(LetterErrorCode.NOT_RECIPIENT));

        assertThat(post("/api/letters/12/open", null)).hasStatus(403).bodyJson().extractingPath("$.code").isEqualTo("NOT_RECIPIENT");
    }

    @Test
    void 편지_하나_보기는_요약을_내려준다() {
        given(letterViewService.view(42L, 12L)).willReturn(new LetterViewService.View(12L, "커비", "SOCK", null,
                null, "본문", null, "11110", com.example.demo.letter.domain.LetterStatus.DRAFT, null, null));

        MvcTestResult result = mvc.get().uri("/api/letters/12").cookie(new Cookie(SessionCookies.NAME, "good")).exchange();

        assertThat(result).hasStatus(200).bodyJson().isLenientlyEqualTo(
                "{\"letterId\":12,\"senderNickname\":\"커비\",\"content\":\"본문\",\"photo\":null,\"status\":\"DRAFT\"}");
    }

    @Test
    void 내_편지가_아니면_편지_하나_보기는_403() {
        given(letterViewService.view(42L, 12L)).willThrow(new LetterException(LetterErrorCode.NOT_LETTER_OWNER));

        assertThat(mvc.get().uri("/api/letters/12").cookie(new Cookie(SessionCookies.NAME, "good")).exchange())
                .hasStatus(403).bodyJson().extractingPath("$.code").isEqualTo("NOT_LETTER_OWNER");
    }

    @Test
    void 편지_열기와_편지_하나_보기_응답은_캐시하지_않는다() {
        given(letterOpenService.open(42L, 12L)).willReturn(new LetterOpenService.Opened("커비", "혜지", "SOCK", null, null,
                "본문", null, null, "11110", "11440", null, null, null));
        given(letterViewService.view(42L, 12L)).willReturn(new LetterViewService.View(12L, "커비", "SOCK", null,
                null, "본문", null, "11110", com.example.demo.letter.domain.LetterStatus.DRAFT, null, null));

        MvcTestResult opened = post("/api/letters/12/open", null);
        MvcTestResult viewed = mvc.get().uri("/api/letters/12").cookie(new Cookie(SessionCookies.NAME, "good")).exchange();

        assertThat(opened.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        assertThat(viewed.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
    }
}
