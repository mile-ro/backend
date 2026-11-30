package com.example.demo.letterevent.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.global.exception.BusinessException;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letterevent.exception.LetterEventErrorCode;
import com.example.demo.letterevent.exception.LetterEventException;
import com.example.demo.user.domain.User;
import java.time.Instant;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class LetterEventTest {

    private static final Instant EVENT_AT = Instant.parse("2026-12-01T00:00:00Z"); // 이벤트가 일어난 시각
    private static final User USER = User.create(null, null, EVENT_AT);
    private static final Letter LETTER = Letter.create(USER, "민수", "잘 지내?", null, "11110", EVENT_AT);
    private static final String PROPS = "{\"channel\":\"kakao\"}";

    @Nested
    class create {

        @Test
        void 정상_생성하면_필드가_세팅된다() {
            LetterEvent event = LetterEvent.create(USER, LETTER, LetterEventType.OPEN, "kakao", PROPS, EVENT_AT);

            assertThat(event.getUser()).isSameAs(USER);
            assertThat(event.getLetter()).isSameAs(LETTER);
            assertThat(event.getEvent()).isEqualTo(LetterEventType.OPEN);
            assertThat(event.getSource()).isEqualTo("kakao");
            assertThat(event.getProps()).isEqualTo(PROPS);
            assertThat(event.getCreatedAt()).isEqualTo(EVENT_AT);
        }

        @Test
        void 편지_출처_props는_null이어도_생성된다() {
            LetterEvent event = LetterEvent.create(USER, null, LetterEventType.SHARE, null, null, EVENT_AT);

            assertThat(event.getLetter()).isNull();
            assertThat(event.getSource()).isNull();
            assertThat(event.getProps()).isNull();
        }

        @Test
        void 모든_이벤트_종류로_생성할_수_있다() {
            for (LetterEventType type : LetterEventType.values()) {
                LetterEvent event = LetterEvent.create(USER, LETTER, type, null, null, EVENT_AT);

                assertThat(event.getEvent()).isEqualTo(type);
            }
        }

        @Test
        void 사용자가_null이면_USER_REQUIRED() {
            assertCode(() -> LetterEvent.create(null, LETTER, LetterEventType.OPEN, null, null, EVENT_AT),
                    LetterEventErrorCode.USER_REQUIRED);
        }

        @Test
        void 이벤트가_null이면_EVENT_REQUIRED() {
            assertCode(() -> LetterEvent.create(USER, LETTER, null, null, null, EVENT_AT),
                    LetterEventErrorCode.EVENT_REQUIRED);
        }

        @Test
        void 시각이_null이면_CREATED_AT_REQUIRED() {
            assertCode(() -> LetterEvent.create(USER, LETTER, LetterEventType.OPEN, null, null, null),
                    LetterEventErrorCode.CREATED_AT_REQUIRED);
        }
    }

    @Nested
    class from {

        @Test
        void 정의된_이름이면_대소문자와_관계없이_변환된다() {
            assertThat(LetterEventType.from("open")).isEqualTo(LetterEventType.OPEN);
            assertThat(LetterEventType.from("SEAL")).isEqualTo(LetterEventType.SEAL);
            assertThat(LetterEventType.from("Share")).isEqualTo(LetterEventType.SHARE);
        }

        @Test
        void 정의되지_않은_이름이면_UNKNOWN_EVENT() {
            assertCode(() -> LetterEventType.from("delete"), LetterEventErrorCode.UNKNOWN_EVENT);
        }

        @Test
        void null_또는_blank면_UNKNOWN_EVENT() {
            assertCode(() -> LetterEventType.from(null), LetterEventErrorCode.UNKNOWN_EVENT);
            assertCode(() -> LetterEventType.from(" "), LetterEventErrorCode.UNKNOWN_EVENT);
        }
    }

    private void assertCode(Runnable action, LetterEventErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(LetterEventException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
