package com.example.demo.global.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private final MockMvcTester mvc = MockMvcTester.of(List.of(new FailingController()),
                    builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build())
            .withHttpMessageConverters(List.of(new JacksonJsonHttpMessageConverter()));

    @Test
    void 깨진_JSON이면_400과_INVALID_REQUEST() {
        MvcTestResult result = mvc.post().uri("/test/body")
                .contentType(MediaType.APPLICATION_JSON).content("{ 깨진 JSON").exchange();

        assertError(result, 400, CommonErrorCode.INVALID_REQUEST);
    }

    @Test
    void 필요한_값이_빠지면_400과_INVALID_REQUEST() {
        assertError(mvc.get().uri("/test/param").exchange(), 400, CommonErrorCode.INVALID_REQUEST);
    }

    @Test
    void 메서드가_틀리면_405와_METHOD_NOT_ALLOWED() {
        assertError(mvc.delete().uri("/test/param").exchange(), 405, CommonErrorCode.METHOD_NOT_ALLOWED);
    }

    @Test
    void 상태를_따로_정하지_않은_업무_에러_코드는_400이다() {
        assertThat(com.example.demo.user.exception.UserErrorCode.INVALID_EMAIL.status())
                .isEqualTo(org.springframework.http.HttpStatus.BAD_REQUEST);
    }

    @Test
    void 예상_못_한_에러는_500이고_원인을_응답에_넣지_않는다() {
        MvcTestResult result = mvc.get().uri("/test/unexpected").exchange();

        assertError(result, 500, CommonErrorCode.INTERNAL_ERROR);
        assertThat(result).bodyText().doesNotContain("secret");
    }

    private void assertError(MvcTestResult result, int status, CommonErrorCode code) {
        assertThat(result).hasStatus(status).bodyJson()
                .isStrictlyEqualTo("{\"code\":\"%s\",\"message\":\"%s\"}".formatted(code.name(), code.getMessage()));
    }

    @RestController
    static class FailingController {

        record Body(String name) {
        }

        @PostMapping("/test/body")
        void body(@RequestBody Body body) {
        }

        @GetMapping("/test/param")
        void param(@RequestParam("name") String name) {
        }

        @GetMapping("/test/unexpected")
        void unexpected() {
            throw new IllegalStateException("secret: SELECT * FROM users");
        }
    }
}
