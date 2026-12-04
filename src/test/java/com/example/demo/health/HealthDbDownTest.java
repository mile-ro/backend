package com.example.demo.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** DB를 진짜로 끄고 확인한다. 끈 DB를 다른 테스트가 쓰지 않게 컨텍스트를 따로 두고 버린다. */
@SpringBootTest(properties = "spring.datasource.hikari.connection-timeout=1000")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DirtiesContext
class HealthDbDownTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private PostgreSQLContainer postgres;

    @Test
    void DB가_꺼지면_503이다() {
        postgres.stop();

        var result = assertThat(mvc.get().uri("/actuator/health")).hasStatus(503).bodyJson();

        result.extractingPath("$.status").isEqualTo("DOWN");
        result.doesNotHavePath("$.components");
    }
}
