package com.example.demo.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** 운영 기본값(SWAGGER_ENABLED 없음)에서는 명세와 화면이 열리지 않는다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OpenApiDisabledTest {

    @Autowired MockMvcTester mvc;

    @ParameterizedTest
    @ValueSource(strings = {"/api/docs", "/api/swagger-ui/index.html", "/api/swagger-ui.html"})
    void 기본_설정에서는_Swagger가_열리지_않는다(String path) {
        assertThat(mvc.get().uri(path)).hasStatus(404);
    }
}
