package com.example.demo.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.global.exception.BusinessException;
import com.example.demo.photo.exception.PhotoErrorCode;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class PhotoStorageTest {

    private static final long MAX = 5 * 1024 * 1024;
    private static final StaticCredentialsProvider CREDS =
            StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"));

    private final PhotoStorage storage = new PhotoStorage(
            S3Presigner.builder().region(Region.AP_NORTHEAST_2).credentialsProvider(CREDS).build(),
            S3Client.builder().region(Region.AP_NORTHEAST_2).credentialsProvider(CREDS).build(),
            "test-bucket", 300, MAX);

    @Test
    void 발급된_URL은_버킷_키_만료_서명을_포함하고_크기와_타입이_서명된다() {
        PhotoStorage.UploadUrl r = storage.issueUploadUrl("image/png", 1000);

        assertThat(r.key()).matches("letters/[0-9a-f-]{36}\\.png");
        assertThat(r.uploadUrl()).contains("test-bucket", r.key(), "X-Amz-Expires=300", "X-Amz-Signature=");
        assertThat(r.uploadUrl()).containsIgnoringCase("content-length").containsIgnoringCase("content-type");
    }

    @Test
    void 허용되지_않는_타입과_잘못된_크기는_거절한다() {
        assertCode(() -> storage.issueUploadUrl("image/gif", 1000), PhotoErrorCode.UNSUPPORTED_CONTENT_TYPE);
        assertCode(() -> storage.issueUploadUrl("image/png", 0), PhotoErrorCode.INVALID_CONTENT_LENGTH);
        assertCode(() -> storage.issueUploadUrl("image/png", MAX + 1), PhotoErrorCode.PHOTO_TOO_LARGE);
        assertThat(storage.issueUploadUrl("image/png", MAX).key()).isNotBlank(); // 경계값은 허용
    }

    @Test
    void 우리가_발급한_형식이_아닌_key는_거절한다() {
        String ok = storage.issueUploadUrl("image/jpeg", 1).key();
        PhotoStorage.validateKey(ok);

        for (String bad : new String[] {null, "", "../etc/passwd", "letters/x.png", "other/" + ok.substring(8)}) {
            assertCode(() -> PhotoStorage.validateKey(bad), PhotoErrorCode.INVALID_PHOTO_KEY);
        }
    }

    private static void assertCode(Runnable r, PhotoErrorCode code) {
        assertThatThrownBy(r::run).isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(code);
    }
}
