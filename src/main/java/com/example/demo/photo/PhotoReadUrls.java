package com.example.demo.photo;

import com.example.demo.photo.exception.PhotoException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * 비공개 버킷의 사진을 잠깐 볼 수 있는 presigned GET 주소. 버킷을 공개하지 않고 이 주소만 내려준다.
 * 서명은 서버 안에서만 계산해서 S3를 부르지 않는다(지도에 핀이 많아도 요청 수가 늘지 않음).
 */
@Service
public class PhotoReadUrls {

    private final S3Presigner presigner;
    private final String bucket;
    private final Duration ttl;

    public PhotoReadUrls(S3Presigner presigner,
                         @Value("${app.s3.bucket}") String bucket,
                         @Value("${app.s3.read-url-ttl-seconds:300}") long ttlSeconds) {
        this.presigner = presigner;
        this.bucket = bucket;
        this.ttl = Duration.ofSeconds(ttlSeconds);
    }

    Duration ttl() {
        return ttl;
    }

    /** key가 없거나 우리가 발급한 모양이 아니면 null. 이상한 값 하나 때문에 지도 전체가 실패하지 않게 한다. */
    public String urlOrNull(String key) {
        if (key == null) return null;
        try {
            PhotoStorage.validateKey(key);
        } catch (PhotoException e) {
            return null;
        }
        return presigner.presignGetObject(r -> r
                .signatureDuration(ttl)
                .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(key).build()))
                .url().toString();
    }
}
