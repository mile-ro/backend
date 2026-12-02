package com.example.demo.photo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/photos")
@RequiredArgsConstructor
class PhotoController {

    private final PhotoStorage storage;

    record UploadUrlRequest(@NotBlank String contentType, @Positive long contentLength) {}

    @PostMapping("/upload-url")
    PhotoStorage.UploadUrl uploadUrl(@Valid @RequestBody UploadUrlRequest req) {
        return storage.issueUploadUrl(req.contentType(), req.contentLength());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@RequestParam String key) {
        storage.delete(key);
    }
}
