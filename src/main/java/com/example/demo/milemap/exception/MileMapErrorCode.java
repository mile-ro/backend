package com.example.demo.milemap.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum MileMapErrorCode implements ErrorCode {
    OWNER_REQUIRED("주인은 필수입니다."),
    KIND_REQUIRED("마일맵 종류는 필수입니다."),
    NAME_REQUIRED("이름은 필수입니다."),
    NAME_TOO_LONG("이름은 20자 이하여야 합니다."),
    INVALID_SIGUNGU_CODE("시군구 코드는 5자리 숫자여야 합니다."),
    INVALID_MANAGE_TOKEN_HASH("관리 토큰 해시는 64자리 hex여야 합니다."),
    OPENS_AT_REQUIRED("오픈 시각은 필수입니다."),
    CREATED_AT_REQUIRED("생성 시각은 필수입니다."),
    LANDMARK_LAYOUT_INVALID("장식 배치 값이 올바르지 않습니다."),
    RAILWAY_INVALID("기찻길 값이 올바르지 않습니다."),
    // 없는 토큰과 새로 받아서 무효가 된 옛 토큰을 구분하지 않는다. 구분해서 알려 주면 토큰을 떠볼 수 있기 때문.
    INVALID_MANAGE_TOKEN("관리 링크가 올바르지 않거나 더 이상 쓸 수 없습니다.", HttpStatus.NOT_FOUND),
    MAILBOX_NOT_FOUND("마일맵을 찾을 수 없습니다.", HttpStatus.NOT_FOUND),
    NOT_MAILBOX_OWNER("내 마일맵이 아닙니다.", HttpStatus.FORBIDDEN),
    INVALID_LOCATION("올바르지 않은 지역입니다."),
    SEASON_CLOSED("지금은 마일맵을 만들 수 없는 기간입니다.", HttpStatus.FORBIDDEN),
    MAILBOX_ALREADY_EXISTS("이미 내 마일맵이 있습니다.", HttpStatus.CONFLICT);

    private final String message;
    private final HttpStatus status;

    /** 도메인 검증 실패(서버가 잘못 만든 값)는 기본 400. API 계약에 있는 에러만 따로 정한다. */
    MileMapErrorCode(String message) {
        this(message, HttpStatus.BAD_REQUEST);
    }

    MileMapErrorCode(String message, HttpStatus status) {
        this.message = message;
        this.status = status;
    }

    @Override
    public HttpStatus status() {
        return status;
    }
}
