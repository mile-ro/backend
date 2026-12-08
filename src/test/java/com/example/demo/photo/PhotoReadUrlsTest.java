package com.example.demo.photo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import java.util.Map;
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

    @Test
    void 만료_설정이_없으면_5분이다() {
        try (var ctx = new AnnotationConfigApplicationContext()) {
            ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("t", Map.of("app.s3.bucket", "test-bucket")));
            ctx.registerBean(S3Presigner.class, () -> S3Presigner.builder().region(Region.AP_NORTHEAST_2)
                    .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"))).build());
            ctx.register(PhotoReadUrls.class);
            ctx.refresh();

            assertThat(ctx.getBean(PhotoReadUrls.class).urlOrNull("letters/7/envelope/3f2a8c1e-0000-4000-8000-000000000001.png"))
                    .contains("X-Amz-Expires=300");
        }
    }
}
