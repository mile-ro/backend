package com.example.demo.sigungu;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class SigunguConfig {

    @Bean
    SigunguCatalog sigunguCatalog() {
        return SigunguCatalog.fromClasspath();
    }
}
