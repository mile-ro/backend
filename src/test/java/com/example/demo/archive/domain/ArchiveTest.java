package com.example.demo.archive.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.archive.exception.ArchiveErrorCode;
import com.example.demo.archive.exception.ArchiveException;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.letter.domain.Letter;
import com.example.demo.user.domain.User;
import java.time.Instant;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class ArchiveTest {

    private static final Instant LETTER_CREATED_AT = Instant.parse("2026-12-01T00:00:00Z"); // 편지를 만든 시각
    private static final Instant SEALED_AT = Instant.parse("2026-12-02T00:00:00Z");         // 봉인한 시각
    private static final Instant ARCHIVED_AT = Instant.parse("2026-12-05T00:00:00Z");       // 보관한 시각
    private static final String VALID_HASH = "a".repeat(64);

    private static final User SENDER = User.create("sender@b.com", null, LETTER_CREATED_AT);
    private static final User OWNER = User.create("owner@b.com", null, LETTER_CREATED_AT);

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

            Archive archive = Archive.create(OWNER, letter, ARCHIVED_AT);

            assertThat(archive.getUser()).isSameAs(OWNER);
            assertThat(archive.getLetter()).isSameAs(letter);
            assertThat(archive.getArchivedAt()).isEqualTo(ARCHIVED_AT);
        }

        @Test
        void 보낸_사람도_자기_편지를_보관할_수_있다() {
            Archive archive = Archive.create(SENDER, sealedLetter(), ARCHIVED_AT);

            assertThat(archive.getUser()).isSameAs(SENDER);
        }

        @Test
        void 사용자가_null이면_USER_REQUIRED() {
            assertCode(() -> Archive.create(null, sealedLetter(), ARCHIVED_AT),
                    ArchiveErrorCode.USER_REQUIRED);
        }

        @Test
        void 편지가_null이면_LETTER_REQUIRED() {
            assertCode(() -> Archive.create(OWNER, null, ARCHIVED_AT),
                    ArchiveErrorCode.LETTER_REQUIRED);
        }

        @Test
        void 봉인되지_않은_편지면_LETTER_NOT_SEALED() {
            assertCode(() -> Archive.create(OWNER, draftLetter(), ARCHIVED_AT),
                    ArchiveErrorCode.LETTER_NOT_SEALED);
        }

        @Test
        void 보관_시각이_null이면_ARCHIVED_AT_REQUIRED() {
            assertCode(() -> Archive.create(OWNER, sealedLetter(), null),
                    ArchiveErrorCode.ARCHIVED_AT_REQUIRED);
        }
    }

    private void assertCode(Runnable action, ArchiveErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ArchiveException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
