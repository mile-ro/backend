package com.example.demo.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** 서버 안의 Alloy(infra)가 가져가는 지표 주소. 알림에 쓰는 지표가 빠지지 않았는지 확인한다. */
@SpringBootTest(properties = "management.prometheus.metrics.export.enabled=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PrometheusEndpointTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void 알림에_쓰는_지표를_내보낸다() {
        mvc.get().uri("/actuator/health").exchange(); // 요청 수·응답 시간 지표가 생기게 한 번 부른다

        var result = assertThat(mvc.get().uri("/actuator/prometheus")).hasStatus(200);

        result.bodyText()
                .contains("hikaricp_connections_active") // DB 연결 수
                .contains("http_server_requests_seconds_count") // 요청 수 (status 라벨로 5xx)
                .contains("http_server_requests_seconds_bucket") // 응답 시간 구간 (slo 설정)
                .contains("le=\"0.005\"") // 100ms 미만 구간 (없으면 백분위수가 90/95/99ms로 고정된다)
                .contains("le=\"0.3\"") // Grafana 「0.3초 넘은 비율」이 직접 쓰는 구간
                .contains("jvm_memory_used_bytes"); // 메모리
    }
}
