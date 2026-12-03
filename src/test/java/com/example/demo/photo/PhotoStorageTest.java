package com.example.demo.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.global.exception.BusinessException;
import com.example.demo.photo.exception.PhotoErrorCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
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
            "test-bucket", 60, MAX);

    @Test
    void 발급된_URL은_버킷_키_만료_서명을_포함하고_크기와_타입이_서명된다() {
        PhotoStorage.UploadUrl r = storage.issueUploadUrl(7, "LETTER_PHOTO", "image/png", 1000);

        assertThat(r.key()).matches("letters/7/photo/[0-9a-f-]{36}\\.png");
        assertThat(r.uploadUrl()).contains("test-bucket", r.key(), "X-Amz-Expires=60", "X-Amz-Signature=");
        assertThat(r.uploadUrl()).containsIgnoringCase("content-length").containsIgnoringCase("content-type");
    }

    @Test
    void 허용되지_않는_타입과_잘못된_크기는_거절한다() {
        assertCode(() -> storage.issueUploadUrl(7, "LETTER_PHOTO", "image/gif", 1000), PhotoErrorCode.UNSUPPORTED_CONTENT_TYPE);
        assertCode(() -> storage.issueUploadUrl(7, "LETTER_PHOTO", "image/png", 0), PhotoErrorCode.INVALID_CONTENT_LENGTH);
        assertCode(() -> storage.issueUploadUrl(7, "LETTER_PHOTO", "image/png", MAX + 1), PhotoErrorCode.PHOTO_TOO_LARGE);
        assertThat(storage.issueUploadUrl(7, "LETTER_PHOTO", "image/png", MAX).key()).isNotBlank(); // 경계값은 허용
        assertCode(() -> storage.issueUploadUrl(0, "LETTER_PHOTO", "image/png", 1000), PhotoErrorCode.INVALID_PHOTO_KEY); // 편지 번호는 양수
    }

    @Test
    void 용도에_따라_key의_폴더가_나뉘고_없는_용도는_거절한다() {
        assertThat(storage.issueUploadUrl(7, "ENVELOPE_IMAGE", "image/png", 1).key()).matches("letters/7/envelope/[0-9a-f-]{36}\\.png");
        PhotoStorage.validateKey(storage.issueUploadUrl(7, "ENVELOPE_IMAGE", "image/png", 1).key());

        for (String bad : new String[] {null, "", "BAD", "letter_photo"}) {
            assertCode(() -> storage.issueUploadUrl(7, bad, "image/png", 1), PhotoErrorCode.INVALID_PURPOSE);
        }
    }

    @Test
    void contentType이_null이어도_500이_아니라_UNSUPPORTED_CONTENT_TYPE으로_거절한다() {
        assertCode(() -> storage.issueUploadUrl(7, "LETTER_PHOTO", null, 1000), PhotoErrorCode.UNSUPPORTED_CONTENT_TYPE);
    }

    @Test
    void 우리가_발급한_형식이_아닌_key는_거절한다() {
        String ok = storage.issueUploadUrl(7, "LETTER_PHOTO", "image/jpeg", 1).key();
        PhotoStorage.validateKey(ok);

        for (String bad : new String[] {null, "", "../etc/passwd", "letters/x.png", "letters/7/x.png", "letters/7/photo/x.png", "other/" + ok.substring(8), "letters/" + ok.substring(10), "letters/0/" + ok.substring(10), "letters/-1/" + ok.substring(10), "letters/7/" + ok.substring(16), "letters/7/other/" + ok.substring(16)}) {
            assertCode(() -> PhotoStorage.validateKey(bad), PhotoErrorCode.INVALID_PHOTO_KEY);
        }
    }

    private static final String KEY = "letters/7/photo/123e4567-e89b-12d3-a456-426614174000.png";

    private PhotoStorage withS3(S3Client s3) {
        return new PhotoStorage(S3Presigner.builder().region(Region.AP_NORTHEAST_2).credentialsProvider(CREDS).build(),
                s3, "test-bucket", 60, MAX);
    }

    private static S3Client headReturns(String type, long size) {
        S3Client s3 = mock(S3Client.class);
        when(s3.headObject(any(HeadObjectRequest.class)))
                .thenReturn(HeadObjectResponse.builder().contentType(type).contentLength(size).build());
        return s3;
    }

    @Test
    void confirm은_S3의_실제_값을_돌려준다() {
        var meta = withS3(headReturns("image/png", 1234)).confirm(KEY);

        assertThat(meta).isEqualTo(new PhotoStorage.PhotoMeta(KEY, "image/png", 1234));
    }

    @Test
    void confirm은_없거나_조건이_다른_객체를_거절한다() {
        S3Client missing = mock(S3Client.class);
        when(missing.headObject(any(HeadObjectRequest.class))).thenThrow(NoSuchKeyException.builder().build());

        assertCode(() -> withS3(missing).confirm(KEY), PhotoErrorCode.PHOTO_NOT_UPLOADED);
        assertCode(() -> withS3(headReturns("image/jpeg", 10)).confirm(KEY), PhotoErrorCode.PHOTO_MISMATCH); // 확장자와 타입 불일치
        assertCode(() -> withS3(headReturns("image/png", MAX + 1)).confirm(KEY), PhotoErrorCode.PHOTO_MISMATCH);
        assertCode(() -> withS3(headReturns("image/png", 10)).confirm("bad"), PhotoErrorCode.INVALID_PHOTO_KEY);
    }

    @Test
    void confirm은_S3_객체의_contentType이_없으면_PHOTO_MISMATCH로_거절한다() {
        assertCode(() -> withS3(headReturns(null, 10)).confirm(KEY), PhotoErrorCode.PHOTO_MISMATCH);
    }

    @Test
    void delete는_형식이_맞는_key만_S3에_요청한다() {
        S3Client s3 = mock(S3Client.class);
        withS3(s3).delete(KEY);

        verify(s3).deleteObject(any(DeleteObjectRequest.class));
        assertCode(() -> withS3(s3).delete("../x"), PhotoErrorCode.INVALID_PHOTO_KEY);
    }

    private static void assertCode(Runnable r, PhotoErrorCode code) {
        assertThatThrownBy(r::run).isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(code);
    }
}
