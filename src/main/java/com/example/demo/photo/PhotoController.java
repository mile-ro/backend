package com.example.demo.photo;

import com.example.demo.global.auth.LoginUser;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/letters/{letterId}/photo")
@RequiredArgsConstructor
public class PhotoController {

    private final PhotoService photoService;

    /** 파일 크기 검증은 편지 편집 권한을 확인한 뒤 진행한다. */
    public record UploadUrlRequest(
            @Schema(allowableValues = {"LETTER_PHOTO", "ENVELOPE_IMAGE", "CHARACTER_FACE"}) String purpose,
            @Schema(description = "CHARACTER_FACE는 image/png만 허용", example = "image/png") String contentType,
            @Schema(description = "파일 크기(바이트). CHARACTER_FACE는 1~1,048,576", example = "124032") Long contentLength) {

        @JsonCreator
        public static UploadUrlRequest fromJson(@JsonProperty("purpose") String purpose,
                                                @JsonProperty("contentType") String contentType,
                                                @JsonProperty("contentLength") JsonNode length) {
            if (length == null || length.isNull()) return new UploadUrlRequest(purpose, contentType, null);
            if (PhotoPurpose.CHARACTER_FACE.name().equals(purpose)) {
                Long bytes = length.isIntegralNumber() && length.canConvertToLong() ? length.longValue() : null;
                return new UploadUrlRequest(purpose, contentType, bytes);
            }
            if (length.isString()) {
                String raw = length.asString().trim();
                Long bytes = raw.isEmpty() || raw.equals("null") ? null : Long.valueOf(raw);
                return new UploadUrlRequest(purpose, contentType, bytes);
            }
            if (!length.isNumber()) throw new IllegalArgumentException("contentLength");
            return new UploadUrlRequest(purpose, contentType, length.asLong());
        }
    }

    @PostMapping("/upload-url")
    public PhotoStorage.UploadUrl uploadUrl(@LoginUser Long userId, @PathVariable Long letterId,
                                            @RequestBody UploadUrlRequest req) {
        return photoService.issueUploadUrl(userId, letterId, req.purpose(), req.contentType(),
                req.contentLength() == null ? 0 : req.contentLength());
    }

    @DeleteMapping
    public ResponseEntity<Void> delete(@LoginUser Long userId, @PathVariable Long letterId) {
        photoService.deletePhoto(userId, letterId);
        return ResponseEntity.noContent().build();
    }
}
