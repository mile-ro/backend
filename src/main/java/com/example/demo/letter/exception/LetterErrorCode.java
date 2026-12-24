package com.example.demo.letter.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum LetterErrorCode implements ErrorCode {
    SENDER_REQUIRED("보낸 사람은 필수입니다."),
    NICKNAME_REQUIRED("닉네임은 필수입니다."),
    NICKNAME_TOO_LONG("닉네임은 10자 이하여야 합니다."),
    INVALID_NICKNAME("닉네임에 쓸 수 없는 글자가 있습니다."),
    HANMADI_REQUIRED("한마디는 필수입니다."),
    HANMADI_TOO_LONG("한마디는 100자 이하여야 합니다."),
    INVALID_SIGUNGU_CODE("시군구 코드는 5자리 숫자여야 합니다."),
    CREATED_AT_REQUIRED("생성 시각은 필수입니다."),
    ALREADY_SEALED("이미 봉인된 편지입니다.", HttpStatus.CONFLICT),
    SHARE_TOKEN_HASH_REQUIRED("공유 토큰 해시는 필수입니다."),
    INVALID_SHARE_TOKEN_HASH("공유 토큰 해시는 64자리 hex여야 합니다."),
    SEALED_AT_REQUIRED("봉인 시각은 필수입니다."),
    MILEMAP_REQUIRED("마일맵은 필수입니다."),
    DISTANCE_LETTER_CLOSED("지금은 마일맵 없이 편지를 쓸 수 없습니다.", HttpStatus.FORBIDDEN),
    MAILBOX_NOT_FOUND("마일맵을 찾을 수 없습니다.", HttpStatus.NOT_FOUND),
    MAILBOX_OWNER_CANNOT_WRITE("내 마일맵에는 편지를 쓸 수 없습니다.", HttpStatus.FORBIDDEN),
    MAILBOX_CLOSED("이미 닫힌 마일맵입니다.", HttpStatus.CONFLICT),
    ALREADY_WROTE("이 마일맵에는 이미 편지를 보냈습니다.", HttpStatus.CONFLICT),
    LETTER_NOT_FOUND("편지를 찾을 수 없습니다.", HttpStatus.NOT_FOUND),
    NOT_LETTER_OWNER("내가 쓴 편지가 아닙니다.", HttpStatus.FORBIDDEN),
    INVALID_ENVELOPE_DECORATION("봉투 꾸미기 값은 16KB 이하의 JSON 객체여야 합니다."),
    CONTENT_TOO_LONG("본문은 1,000자 이하여야 합니다."),
    INVALID_REGION("존재하지 않는 출발 지역입니다."),
    INVALID_ENVELOPE("봉투 값이 올바르지 않습니다."),
    INVALID_PHOTO_LAYOUT("사진 위치 값이 올바르지 않습니다."),
    MISSING_FIELDS("본문과 출발 지역을 모두 채워야 봉인할 수 있습니다."),
    NOT_MAILBOX_LETTER("크리스마스 편지만 이 방법으로 봉인할 수 있습니다."),
    NOT_RECIPIENT("받는 사람이 아닙니다.", HttpStatus.FORBIDDEN),
    NOT_YET_ARRIVED("아직 도착하지 않은 편지입니다.", HttpStatus.CONFLICT);

    private final String message;
    private final HttpStatus status;

    LetterErrorCode(String message) {
        this(message, HttpStatus.BAD_REQUEST);
    }

    LetterErrorCode(String message, HttpStatus status) {
        this.message = message;
        this.status = status;
    }

    @Override
    public HttpStatus status() {
        return status;
    }
}
