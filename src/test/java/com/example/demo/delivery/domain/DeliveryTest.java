package com.example.demo.delivery.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.delivery.exception.DeliveryErrorCode;
import com.example.demo.delivery.exception.DeliveryException;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.exception.ErrorCode;
import com.example.demo.letter.domain.Letter;
import com.example.demo.user.domain.User;
import java.time.Instant;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class DeliveryTest {

    private static final Instant LETTER_CREATED_AT = Instant.parse("2026-12-01T00:00:00Z"); // 편지를 만든 시각
    private static final Instant SEALED_AT = Instant.parse("2026-12-02T00:00:00Z");         // 봉인한 시각
    private static final Instant DELIVERY_CREATED_AT = Instant.parse("2026-12-02T12:00:00Z"); // 배송 레코드를 만든 시각
    private static final Instant ARRIVED_AT = Instant.parse("2026-12-04T00:00:00Z");        // 계산된 도착 시각
    private static final String VALID_HASH = "a".repeat(64);

    private static final User SENDER = User.create("sender@b.com", null, LETTER_CREATED_AT);
    private static final User RECIPIENT = User.create("recipient@b.com", null, LETTER_CREATED_AT);

    private static Letter sealedLetter() {
        Letter letter = Letter.create(SENDER, "민수", "잘 지내?", null, "11110", LETTER_CREATED_AT);
        letter.sealDistance(VALID_HASH, SEALED_AT);
        return letter;
    }

    private static Letter draftLetter() {
        return Letter.create(SENDER, "민수", "잘 지내?", null, "11110", LETTER_CREATED_AT);
    }

    @Nested
    class create {

        @Test
        void 정상_생성하면_필드가_세팅된다() {
            Letter letter = sealedLetter();

            Delivery delivery = Delivery.create(letter, RECIPIENT, "26110", ARRIVED_AT, DELIVERY_CREATED_AT);

            assertThat(delivery.getLetter()).isSameAs(letter);
            assertThat(delivery.getRecipient()).isSameAs(RECIPIENT);
            assertThat(delivery.getArrivalSigunguCode()).isEqualTo("26110");
            assertThat(delivery.getArrivedAt()).isEqualTo(ARRIVED_AT);
            assertThat(delivery.getCreatedAt()).isEqualTo(DELIVERY_CREATED_AT);
        }

        @Test
        void 도착_시군구코드는_null이어도_생성된다() {
            Delivery delivery = Delivery.create(sealedLetter(), RECIPIENT, null, ARRIVED_AT, DELIVERY_CREATED_AT);

            assertThat(delivery.getArrivalSigunguCode()).isNull();
        }

        @Test
        void 도착_시각이_배송_생성_시각과_같으면_생성된다() {
            Delivery delivery = Delivery.create(sealedLetter(), RECIPIENT, "26110", DELIVERY_CREATED_AT, DELIVERY_CREATED_AT);

            assertThat(delivery.getArrivedAt()).isEqualTo(DELIVERY_CREATED_AT);
        }

        @Test
        void 편지가_null이면_LETTER_REQUIRED() {
            assertCode(() -> Delivery.create(null, RECIPIENT, "26110", ARRIVED_AT, DELIVERY_CREATED_AT),
                    DeliveryErrorCode.LETTER_REQUIRED);
        }

        @Test
        void 받는_사람이_null이면_RECIPIENT_REQUIRED() {
            assertCode(() -> Delivery.create(sealedLetter(), null, "26110", ARRIVED_AT, DELIVERY_CREATED_AT),
                    DeliveryErrorCode.RECIPIENT_REQUIRED);
        }

        @Test
        void 봉인되지_않은_편지면_LETTER_NOT_SEALED() {
            assertCode(() -> Delivery.create(draftLetter(), RECIPIENT, "26110", ARRIVED_AT, DELIVERY_CREATED_AT),
                    DeliveryErrorCode.LETTER_NOT_SEALED);
        }

        @Test
        void 받는_사람이_보낸_사람이면_SELF_DELIVERY_NOT_ALLOWED() {
            assertCode(() -> Delivery.create(sealedLetter(), SENDER, "26110", ARRIVED_AT, DELIVERY_CREATED_AT),
                    DeliveryErrorCode.SELF_DELIVERY_NOT_ALLOWED);
        }

        @Test
        void 도착_시군구코드가_5자리_숫자가_아니면_INVALID_ARRIVAL_SIGUNGU_CODE() {
            assertCode(() -> Delivery.create(sealedLetter(), RECIPIENT, "2611", ARRIVED_AT, DELIVERY_CREATED_AT),
                    DeliveryErrorCode.INVALID_ARRIVAL_SIGUNGU_CODE);
            assertCode(() -> Delivery.create(sealedLetter(), RECIPIENT, "2611a", ARRIVED_AT, DELIVERY_CREATED_AT),
                    DeliveryErrorCode.INVALID_ARRIVAL_SIGUNGU_CODE);
        }

        @Test
        void 도착_시각이_null이면_ARRIVED_AT_REQUIRED() {
            assertCode(() -> Delivery.create(sealedLetter(), RECIPIENT, "26110", null, DELIVERY_CREATED_AT),
                    DeliveryErrorCode.ARRIVED_AT_REQUIRED);
        }

        @Test
        void 도착_시각이_배송_생성_시각보다_이르면_ARRIVED_BEFORE_CREATED() {
            Instant beforeCreated = DELIVERY_CREATED_AT.minusSeconds(1);

            assertCode(() -> Delivery.create(sealedLetter(), RECIPIENT, "26110", beforeCreated, DELIVERY_CREATED_AT),
                    DeliveryErrorCode.ARRIVED_BEFORE_CREATED);
        }

        @Test
        void now가_null이면_CREATED_AT_REQUIRED() {
            assertCode(() -> Delivery.create(sealedLetter(), RECIPIENT, "26110", ARRIVED_AT, null),
                    DeliveryErrorCode.CREATED_AT_REQUIRED);
        }
    }

    private void assertCode(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(DeliveryException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
