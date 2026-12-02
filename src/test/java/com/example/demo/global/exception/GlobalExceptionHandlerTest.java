package com.example.demo.global.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.demo.photo.exception.PhotoErrorCode;
import com.example.demo.photo.exception.PhotoException;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    @RestController
    static class ThrowingController {
        @GetMapping("/boom")
        void boom() {
            throw new PhotoException(PhotoErrorCode.PHOTO_TOO_LARGE);
        }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void BusinessException은_400과_code_message로_응답한다() throws Exception {
        mvc.perform(get("/boom"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHOTO_TOO_LARGE"))
                .andExpect(jsonPath("$.message").value(PhotoErrorCode.PHOTO_TOO_LARGE.getMessage()));
    }
}
