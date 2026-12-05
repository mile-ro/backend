package com.example.demo.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.example.demo.global.auth.LoginUserArgumentResolver;
import com.example.demo.global.config.WebConfig;
import com.example.demo.global.exception.GlobalExceptionHandler;
import com.example.demo.letter.exception.LetterErrorCode;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.photo.exception.PhotoErrorCode;
import com.example.demo.photo.exception.PhotoException;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 웹 계층만: 로그인 확인, 요청 매핑, 에러 코드→상태 코드, 응답 모양. 주인·봉인 판정은 PhotoServiceDbTest. */
@WebMvcTest(PhotoController.class)
@Import({SessionCookies.class, LoginUserArgumentResolver.class, WebConfig.class, GlobalExceptionHandler.class})
class PhotoControllerTest {

    private static final String URL = "/api/letters/12/photo/upload-url";
    private static final String BODY = "{\"purpose\":\"LETTER_PHOTO\",\"contentType\":\"image/png\",\"contentLength\":1000}";

    @Autowired MockMvcTester mvc;
    @MockitoBean SessionService sessionService;
    @MockitoBean PhotoService photoService;

    @BeforeEach
    void loggedIn() {
        given(sessionService.authenticate("good")).willReturn(42L);
        given(sessionService.authenticate(isNull())).willThrow(new SessionException(SessionErrorCode.NO_SESSION));
    }

    private MvcTestResult post(String body) {
        return mvc.post().uri(URL).cookie(new Cookie(SessionCookies.NAME, "good"))
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult delete() {
        return mvc.delete().uri("/api/letters/12/photo").cookie(new Cookie(SessionCookies.NAME, "good")).exchange();
    }

    @Test
    void 업로드_주소를_발급하면_key와_uploadUrl을_준다() {
        given(photoService.issueUploadUrl(42L, 12L, "LETTER_PHOTO", "image/png", 1000))
                .willReturn(new PhotoStorage.UploadUrl("letters/12/photo/a.png", "https://s3/x"));

        assertThat(post(BODY)).hasStatus(200).bodyJson()
                .isLenientlyEqualTo("{\"key\":\"letters/12/photo/a.png\",\"uploadUrl\":\"https://s3/x\"}");
    }

    @Test
    void 안_보낸_칸은_null과_0으로_서비스에_넘어가_각자_에러가_된다() {
        post("{}");

        verify(photoService).issueUploadUrl(42L, 12L, null, null, 0L);
    }

    @Test
    void 사진_에러는_코드별로_내려간다() {
        for (PhotoErrorCode code : new PhotoErrorCode[] {PhotoErrorCode.UNSUPPORTED_CONTENT_TYPE,
                PhotoErrorCode.INVALID_CONTENT_LENGTH, PhotoErrorCode.PHOTO_TOO_LARGE, PhotoErrorCode.INVALID_PURPOSE}) {
            willThrow(new PhotoException(code)).given(photoService).issueUploadUrl(any(), anyLong(), any(), any(), anyLong());

            assertThat(post(BODY)).hasStatus(400).bodyJson().extractingPath("$.code").isEqualTo(code.name());
        }
    }

    @Test
    void 남의_편지는_403_없는_편지는_404_봉인된_편지는_409() {
        record Case(LetterErrorCode code, int status) {}
        for (Case c : new Case[] {new Case(LetterErrorCode.NOT_LETTER_OWNER, 403), new Case(LetterErrorCode.LETTER_NOT_FOUND, 404),
                new Case(LetterErrorCode.ALREADY_SEALED, 409)}) {
            willThrow(new LetterException(c.code())).given(photoService).issueUploadUrl(any(), anyLong(), any(), any(), anyLong());
            willThrow(new LetterException(c.code())).given(photoService).deletePhoto(any(), anyLong());

            assertThat(post(BODY)).hasStatus(c.status()).bodyJson().extractingPath("$.code").isEqualTo(c.code().name());
            assertThat(delete()).hasStatus(c.status()).bodyJson().extractingPath("$.code").isEqualTo(c.code().name());
        }
    }

    @Test
    void 삭제는_204() {
        assertThat(delete()).hasStatus(204);
        verify(photoService).deletePhoto(42L, 12L);
    }

    @Test
    void 두_API_모두_세션이_없으면_401() {
        assertThat(mvc.post().uri(URL).contentType(MediaType.APPLICATION_JSON).content(BODY).exchange()).hasStatus(401);
        assertThat(mvc.delete().uri("/api/letters/12/photo").exchange()).hasStatus(401);
        verifyNoInteractions(photoService);
    }
}
