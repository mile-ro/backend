package com.example.demo.photo.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum PhotoErrorCode implements ErrorCode {
    UNSUPPORTED_CONTENT_TYPE("jpeg, png, webp 사진만 올릴 수 있습니다."),
    INVALID_CONTENT_LENGTH("사진 크기가 올바르지 않습니다."),
    PHOTO_TOO_LARGE("사진 크기가 허용 한도를 넘었습니다."),
    INVALID_PURPOSE("사진 용도가 올바르지 않습니다."),
    INVALID_PHOTO_KEY("사진 경로 형식이 올바르지 않습니다."),
    PHOTO_NOT_UPLOADED("업로드된 사진을 찾을 수 없습니다."),
    PHOTO_MISMATCH("업로드된 사진이 허용 조건과 다릅니다."),
    INVALID_CHARACTER_FACE("캐릭터 얼굴은 1 MiB 이하의 가로·세로 각각 200px 이하인 투명 PNG여야 합니다."),
    INVALID_CHARACTER_FACE_KEY("이 편지에 적용할 수 있는 캐릭터 얼굴 키가 아닙니다.");

    private final String message;

    @Override
    public HttpStatus status() {
        return this == PHOTO_NOT_UPLOADED ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
    }
}
