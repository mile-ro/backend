package com.example.demo.photo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class PhotoReadUrlsTest {

    private final PhotoReadUrls urls = new PhotoReadUrls(
            S3Presigner.builder().region(Region.AP_NORTHEAST_2)
                    .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                    .build(),
            "test-bucket", 600);

    @Test
    void 우리가_발급한_key면_버킷_key_만료가_들어간_서명된_읽기_주소를_준다() {
        String key = "letters/7/envelope/3f2a8c1e-0000-4000-8000-000000000001.png";

        assertThat(urls.urlOrNull(key)).contains("test-bucket", key, "X-Amz-Expires=600", "X-Amz-Signature=");
    }

    @Test
    void key가_없거나_우리_모양이_아니면_null이라_지도_전체가_실패하지_않는다() {
        assertThat(urls.urlOrNull(null)).isNull();
        assertThat(urls.urlOrNull("../secret.png")).isNull();
        assertThat(urls.urlOrNull("letters/7/other/a.png")).isNull();
    }
}
