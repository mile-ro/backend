package com.example.demo.emailverification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.emailverification.exception.EmailVerificationErrorCode;
import com.example.demo.emailverification.exception.EmailVerificationException;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.letter.domain.Letter;
import com.example.demo.user.domain.User;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class EmailVerificationTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T00:00:00Z");  // 인증 요청을 만든 시각
    private static final Instant EXPIRES_AT = CREATED_AT.plus(Duration.ofMinutes(15)); // 만료 시각 (호출하는 쪽이 정한다)
    private static final String EMAIL = "a@b.com";
    private static final String VALID_HASH = "a".repeat(64);                           // SHA-256 hex
    private static final User USER = User.create(null, null, CREATED_AT);               // 익명 사용자
    private static final Letter LETTER = Letter.create(USER, "민수", "잘 지내?", null, "11110", CREATED_AT);

    private static Letter sealedLetter() {
        Letter letter = Letter.create(USER, "민수", "잘 지내?", null, "11110", CREATED_AT);
        letter.sealDistance(VALID_HASH, CREATED_AT.plusSeconds(1));
        return letter;
    }

    // 목적에 맞는 상태의 편지: DRAFT/SEAL은 DRAFT 편지, ARCHIVE는 SEALED 편지
    private static Letter letterFor(VerificationPurpose purpose) {
        return purpose == VerificationPurpose.ARCHIVE ? sealedLetter() : LETTER;
    }

    private static EmailVerification newVerification() {
        return EmailVerification.create(USER, EMAIL, VALID_HASH, VerificationPurpose.SEAL, LETTER, EXPIRES_AT, CREATED_AT);
    }

    @Nested
    class create {

        @Test
        void 정상_생성하면_필드가_세팅되고_usedAt은_null이다() {
            EmailVerification v = newVerification();

            assertThat(v.getUser()).isSameAs(USER);
            assertThat(v.getEmail()).isEqualTo(EMAIL);
            assertThat(v.getTokenHash()).isEqualTo(VALID_HASH);
            assertThat(v.getPurpose()).isEqualTo(VerificationPurpose.SEAL);
            assertThat(v.getLetter()).isSameAs(LETTER);
            assertThat(v.getExpiresAt()).isEqualTo(EXPIRES_AT);
            assertThat(v.getUsedAt()).isNull();
            assertThat(v.getCreatedAt()).isEqualTo(CREATED_AT);
        }

        @Test
        void 모든_purpose에서_생성할_수_있다() {
            for (VerificationPurpose purpose : VerificationPurpose.values()) {
                EmailVerification v = EmailVerification.create(USER, EMAIL, VALID_HASH, purpose, letterFor(purpose), EXPIRES_AT, CREATED_AT);

                assertThat(v.getPurpose()).isEqualTo(purpose);
            }
        }

        @Test
        void 만료_기간은_호출하는_쪽이_정한_값_그대로_저장된다() {
            Instant oneHour = CREATED_AT.plus(Duration.ofHours(1));

            EmailVerification v = EmailVerification.create(USER, EMAIL, VALID_HASH, VerificationPurpose.DRAFT, LETTER, oneHour, CREATED_AT);

            assertThat(v.getExpiresAt()).isEqualTo(oneHour);
        }

        @Test
        void DRAFT_SEAL_목적에_이미_봉인된_편지면_LETTER_NOT_DRAFT() {
            assertCode(() -> EmailVerification.create(USER, EMAIL, VALID_HASH, VerificationPurpose.DRAFT, sealedLetter(), EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.LETTER_NOT_DRAFT);
            assertCode(() -> EmailVerification.create(USER, EMAIL, VALID_HASH, VerificationPurpose.SEAL, sealedLetter(), EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.LETTER_NOT_DRAFT);
        }

        @Test
        void ARCHIVE_목적에_봉인되지_않은_편지면_LETTER_NOT_SEALED() {
            assertCode(() -> EmailVerification.create(USER, EMAIL, VALID_HASH, VerificationPurpose.ARCHIVE, LETTER, EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.LETTER_NOT_SEALED);
        }

        @Test
        void 사용자가_null이면_USER_REQUIRED() {
            assertCode(() -> EmailVerification.create(null, EMAIL, VALID_HASH, VerificationPurpose.SEAL, LETTER, EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.USER_REQUIRED);
        }

        @Test
        void 이메일이_null_또는_blank면_EMAIL_REQUIRED() {
            assertCode(() -> EmailVerification.create(USER, null, VALID_HASH, VerificationPurpose.SEAL, LETTER, EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.EMAIL_REQUIRED);
            assertCode(() -> EmailVerification.create(USER, " ", VALID_HASH, VerificationPurpose.SEAL, LETTER, EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.EMAIL_REQUIRED);
        }

        @Test
        void 이메일_형식이_틀리면_INVALID_EMAIL() {
            assertCode(() -> EmailVerification.create(USER, "not-an-email", VALID_HASH, VerificationPurpose.SEAL, LETTER, EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.INVALID_EMAIL);
        }

        @Test
        void 토큰해시가_null_또는_blank면_TOKEN_HASH_REQUIRED() {
            assertCode(() -> EmailVerification.create(USER, EMAIL, null, VerificationPurpose.SEAL, LETTER, EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.TOKEN_HASH_REQUIRED);
            assertCode(() -> EmailVerification.create(USER, EMAIL, " ", VerificationPurpose.SEAL, LETTER, EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.TOKEN_HASH_REQUIRED);
        }

        @Test
        void 토큰해시가_64자리_hex가_아니면_INVALID_TOKEN_HASH() {
            assertCode(() -> EmailVerification.create(USER, EMAIL, "short", VerificationPurpose.SEAL, LETTER, EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.INVALID_TOKEN_HASH);
            assertCode(() -> EmailVerification.create(USER, EMAIL, "g".repeat(64), VerificationPurpose.SEAL, LETTER, EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.INVALID_TOKEN_HASH);
        }

        @Test
        void purpose가_null이면_PURPOSE_REQUIRED() {
            assertCode(() -> EmailVerification.create(USER, EMAIL, VALID_HASH, null, LETTER, EXPIRES_AT, CREATED_AT),
                    EmailVerificationErrorCode.PURPOSE_REQUIRED);
        }

        @Test
        void 편지가_null이면_어떤_purpose든_LETTER_REQUIRED() {
            for (VerificationPurpose purpose : VerificationPurpose.values()) {
                assertCode(() -> EmailVerification.create(USER, EMAIL, VALID_HASH, purpose, null, EXPIRES_AT, CREATED_AT),
                        EmailVerificationErrorCode.LETTER_REQUIRED);
            }
        }

        @Test
        void 만료_시각이_null이면_EXPIRES_AT_REQUIRED() {
            assertCode(() -> EmailVerification.create(USER, EMAIL, VALID_HASH, VerificationPurpose.SEAL, LETTER, null, CREATED_AT),
                    EmailVerificationErrorCode.EXPIRES_AT_REQUIRED);
        }

        @Test
        void 생성_시각이_null이면_CREATED_AT_REQUIRED() {
            assertCode(() -> EmailVerification.create(USER, EMAIL, VALID_HASH, VerificationPurpose.SEAL, LETTER, EXPIRES_AT, null),
                    EmailVerificationErrorCode.CREATED_AT_REQUIRED);
        }

        @Test
        void 만료_시각이_생성_시각보다_이르거나_같으면_EXPIRES_BEFORE_CREATED() {
            assertCode(() -> EmailVerification.create(USER, EMAIL, VALID_HASH, VerificationPurpose.SEAL, LETTER, CREATED_AT.minusSeconds(1), CREATED_AT),
                    EmailVerificationErrorCode.EXPIRES_BEFORE_CREATED);
            assertCode(() -> EmailVerification.create(USER, EMAIL, VALID_HASH, VerificationPurpose.SEAL, LETTER, CREATED_AT, CREATED_AT),
                    EmailVerificationErrorCode.EXPIRES_BEFORE_CREATED);
        }
    }

    @Nested
    class markUsed {

        private static final Instant USED_AT = CREATED_AT.plus(Duration.ofMinutes(5)); // 링크를 누른 시각

        @Test
        void 만료_전에_사용하면_usedAt이_세팅된다() {
            EmailVerification v = newVerification();

            v.markUsed(USED_AT);

            assertThat(v.getUsedAt()).isEqualTo(USED_AT);
        }

        @Test
        void 이미_사용했으면_ALREADY_USED이고_기존_시각을_유지한다() {
            EmailVerification v = newVerification();
            v.markUsed(USED_AT);

            assertCode(() -> v.markUsed(USED_AT.plusSeconds(60)), EmailVerificationErrorCode.ALREADY_USED);
            assertThat(v.getUsedAt()).isEqualTo(USED_AT);
        }

        @Test
        void 만료_시각_정각이나_이후에_사용하면_EXPIRED이고_사용_처리되지_않는다() {
            EmailVerification v = newVerification();

            assertCode(() -> v.markUsed(EXPIRES_AT), EmailVerificationErrorCode.EXPIRED);
            assertCode(() -> v.markUsed(EXPIRES_AT.plusSeconds(1)), EmailVerificationErrorCode.EXPIRED);
            assertThat(v.getUsedAt()).isNull();
        }

        @Test
        void 시각이_null이면_USED_AT_REQUIRED이고_사용_처리되지_않는다() {
            EmailVerification v = newVerification();

            assertCode(() -> v.markUsed(null), EmailVerificationErrorCode.USED_AT_REQUIRED);
            assertThat(v.getUsedAt()).isNull();
        }
    }

    @Nested
    class isUsable {

        @Test
        void 만료_전이고_미사용이면_사용할_수_있다() {
            assertThat(newVerification().isUsable(EXPIRES_AT.minusSeconds(1))).isTrue();
        }

        @Test
        void 만료_시각_정각에는_사용할_수_없다() {
            assertThat(newVerification().isUsable(EXPIRES_AT)).isFalse();
        }

        @Test
        void 이미_사용했으면_만료_전이어도_사용할_수_없다() {
            EmailVerification v = newVerification();
            v.markUsed(CREATED_AT.plus(Duration.ofMinutes(5)));

            assertThat(v.isUsable(CREATED_AT.plus(Duration.ofMinutes(6)))).isFalse();
        }

        @Test
        void 확인_시각이_null이면_CHECKED_AT_REQUIRED() {
            assertCode(() -> newVerification().isUsable(null), EmailVerificationErrorCode.CHECKED_AT_REQUIRED);
        }
    }

    private void assertCode(Runnable action, EmailVerificationErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(EmailVerificationException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
