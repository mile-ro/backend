package com.example.demo.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** 배포 스크립트(infra deploy.sh)가 새 컨테이너가 준비됐는지 물어보는 주소를 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HealthEndpointTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void DB에_연결되면_200이고_상태만_알려준다() {
        var result = assertThat(mvc.get().uri("/actuator/health")).hasStatus(200).bodyJson();

        result.extractingPath("$.status").isEqualTo("UP");
        result.doesNotHavePath("$.components"); // DB 종류 같은 내부 정보는 안 보인다
    }

    @ParameterizedTest
    @ValueSource(strings = {"env", "beans", "configprops", "heapdump", "loggers", "metrics"})
    void health가_아닌_관리_주소는_열지_않는다(String endpoint) {
        assertThat(mvc.get().uri("/actuator/" + endpoint)).hasStatus(404);
    }
}
