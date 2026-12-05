package com.example.demo.photo;

import com.example.demo.global.auth.LoginUser;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/letters/{letterId}/photo")
@RequiredArgsConstructor
public class PhotoController {

    private final PhotoService photoService;

    /** 안 보낸 칸은 PhotoStorage가 각자 에러 코드로 거절한다(contentLength는 0으로 넘겨 INVALID_CONTENT_LENGTH). */
    public record UploadUrlRequest(String purpose, String contentType, Long contentLength) {}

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
