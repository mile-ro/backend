package com.example.demo.global.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 엔티티가 시각(now)을 인자로 받으므로, 서비스는 Clock을 주입받아 now를 만든다.
 * 테스트에서는 Clock.fixed로 바꿔 끼워 만료 시각을 정확히 검증할 수 있다.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
