package com.example.demo.photo;

import static com.example.demo.photo.exception.PhotoErrorCode.*;

import com.example.demo.photo.exception.PhotoException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** 사진 업로드용 presigned PUT 발급과 삭제. 수정은 새 key로 업로드한 뒤 이전 key를 delete한다(발급할 때마다 새 key). 암호화(SSE-KMS)는 버킷 기본 설정이 맡는다. */
@Service
public class PhotoStorage {

    private static final Map<String, String> EXT = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");
    private static final Pattern KEY = Pattern.compile("letters/[1-9][0-9]*/(?:(photo|envelope)/[0-9a-f-]{36}\\.(jpg|png|webp)"
            + "|character-face(?:-stored)?/" + CharacterFacePng.UUID_PNG + ")");

    private final S3Presigner presigner;
    private final S3Client s3;
    private final String bucket;
    private final Duration ttl;
    private final long maxBytes;

    public PhotoStorage(S3Presigner presigner, S3Client s3,
                        @Value("${app.s3.bucket}") String bucket,
                        @Value("${app.s3.upload-url-ttl-seconds}") long ttlSeconds,
                        @Value("${app.s3.max-photo-bytes}") long maxBytes) {
        this.presigner = presigner;
        this.s3 = s3;
        this.bucket = bucket;
        this.ttl = Duration.ofSeconds(ttlSeconds);
        this.maxBytes = maxBytes;
    }

    public record UploadUrl(String key, String uploadUrl) {}

    public UploadUrl issueUploadUrl(long letterId, String purpose, String contentType, long contentLength) {
        if (letterId <= 0) throw new PhotoException(INVALID_PHOTO_KEY);
        PhotoPurpose p = PhotoPurpose.parse(purpose);
        if (p == PhotoPurpose.CHARACTER_FACE) {
            CharacterFacePng.validateDeclaration(contentType, contentLength);
        } else {
            if (extOf(contentType) == null) throw new PhotoException(UNSUPPORTED_CONTENT_TYPE);
            if (contentLength <= 0) throw new PhotoException(INVALID_CONTENT_LENGTH);
            if (contentLength > maxBytes) throw new PhotoException(PHOTO_TOO_LARGE);
        }

        String key = "letters/" + letterId + "/" + p.dir() + "/" + UUID.randomUUID() + "." + extOf(contentType);
        // Content-Type·Content-Length가 서명에 포함돼, 신고와 다른 업로드는 S3가 403으로 거절한다.
        String url = presigner.presignPutObject(r -> r
                .signatureDuration(ttl)
                .putObjectRequest(PutObjectRequest.builder()
                        .bucket(bucket).key(key)
                        .contentType(contentType).contentLength(contentLength).build()))
                .url().toString();
        return new UploadUrl(key, url);
    }

    public record PhotoMeta(String key, String contentType, long size) {}

    /** 업로드 후 객체를 S3에서 직접 확인해, 클라이언트가 보낸 값이 아닌 실제 값을 돌려준다. */
    public PhotoMeta confirm(String key) {
        validateKey(key);
        try {
            var head = s3.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
            String ext = key.substring(key.lastIndexOf('.') + 1);
            if (!ext.equals(extOf(head.contentType())) || head.contentLength() <= 0 || head.contentLength() > maxBytes) {
                throw new PhotoException(PHOTO_MISMATCH);
            }
            return new PhotoMeta(key, head.contentType(), head.contentLength());
        } catch (NoSuchKeyException e) {
            throw new PhotoException(PHOTO_NOT_UPLOADED);
        }
    }

    public void delete(String key) {
        validateKey(key);
        s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }

    /** 검증할 때 읽은 바이트만 업로드 URL을 발급하지 않는 경로로 쓴다. */
    void storeCharacterFace(String uploadKey, String storedKey) {
        byte[] bytes;
        try (var response = s3.getObject(GetObjectRequest.builder().bucket(bucket).key(uploadKey).build())) {
            var meta = response.response();
            long length = meta.contentLength();
            if (!CharacterFacePng.CONTENT_TYPE.equals(meta.contentType())
                    || length <= 0 || length > CharacterFacePng.MAX_BYTES) {
                response.abort();
                throw new PhotoException(INVALID_CHARACTER_FACE);
            }
            bytes = response.readNBytes((int) length + 1);
            if (bytes.length != length) {
                response.abort();
                throw new PhotoException(INVALID_CHARACTER_FACE);
            }
        } catch (S3Exception e) {
            if (e.statusCode() == 404) throw new PhotoException(PHOTO_NOT_UPLOADED);
            throw e;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        CharacterFacePng.validate(bytes);
        s3.putObject(PutObjectRequest.builder().bucket(bucket).key(storedKey)
                        .contentType(CharacterFacePng.CONTENT_TYPE).cacheControl("private, no-store").build(),
                RequestBody.fromBytes(bytes));
    }

    /** letter content에 연결할 사진 경로가 우리가 발급한 형식인지 확인한다. (#21 초안 저장에서 호출) */
    // Map.of는 get(null)에서 NPE를 던진다. null이면 허용 목록에 없는 것으로 본다.
    private static String extOf(String contentType) {
        return contentType == null ? null : EXT.get(contentType);
    }

    public static void validateKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) throw new PhotoException(INVALID_PHOTO_KEY);
    }
}
