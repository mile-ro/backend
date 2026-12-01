package com.example.demo.delivery.exception;

import com.example.demo.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum DeliveryErrorCode implements ErrorCode {
    LETTER_REQUIRED("편지 없이는 배송을 만들 수 없습니다."),
    RECIPIENT_REQUIRED("받는 사람은 필수입니다."),
    LETTER_NOT_SEALED("봉인되지 않은 편지는 배송할 수 없습니다."),
    SELF_DELIVERY_NOT_ALLOWED("자신에게 보낸 편지는 배송할 수 없습니다."),
    INVALID_ARRIVAL_SIGUNGU_CODE("도착 시군구 코드는 5자리 숫자여야 합니다."),
    ARRIVED_AT_REQUIRED("도착 시각은 필수입니다."),
    ARRIVED_BEFORE_CREATED("도착 시각은 배송 생성 시각보다 이를 수 없습니다."),
    CREATED_AT_REQUIRED("생성 시각은 필수입니다."),
    BASE_TIME_REQUIRED("도착 시각 계산의 기준 시각은 필수입니다.");

    private final String message;
}
