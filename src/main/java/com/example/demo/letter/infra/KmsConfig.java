package com.example.demo.letter.infra;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.kms.KmsClient;

/** 자격 증명은 기본 체인(EC2 IAM 역할)을 쓴다. 키를 설정에 두지 않는다. */
@Configuration
class KmsConfig {

    @Bean
    KmsClient kmsClient(@Value("${app.kms.region}") String region) {
        return KmsClient.builder().region(Region.of(region)).build();
    }
}
