package com.example.demo.session.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.global.exception.BusinessException;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.user.domain.User;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class SessionTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T00:00:00Z");           // 세션을 만든 시각
    private static final Instant EXPIRES_AT = CREATED_AT.plus(Duration.ofDays(14));             // 만료 시각 (호출하는 쪽이 정한다)
    private static final String VALID_HASH = "a".repeat(64);                                    // SHA-256 hex
    private static final User USER = User.create("a@b.com", null, CREATED_AT);

    @Nested
    class create {

        @Test
        void 정상_생성하면_필드가_세팅되고_revokedAt은_null이다() {
            Session session = Session.create(USER, VALID_HASH, EXPIRES_AT, CREATED_AT);

            assertThat(session.getUser()).isSameAs(USER);
            assertThat(session.getTokenHash()).isEqualTo(VALID_HASH);
            assertThat(session.getExpiresAt()).isEqualTo(EXPIRES_AT);
            assertThat(session.getRevokedAt()).isNull();
            assertThat(session.getCreatedAt()).isEqualTo(CREATED_AT);
        }

        @Test
        void 만료_기간은_호출하는_쪽이_정한_값_그대로_저장된다() {
            Instant oneHour = CREATED_AT.plus(Duration.ofHours(1));

            Session session = Session.create(USER, VALID_HASH, oneHour, CREATED_AT);

            assertThat(session.getExpiresAt()).isEqualTo(oneHour);
        }

        @Test
        void 사용자가_null이면_USER_REQUIRED() {
            assertCode(() -> Session.create(null, VALID_HASH, EXPIRES_AT, CREATED_AT),
                    SessionErrorCode.USER_REQUIRED);
        }

        @Test
        void 토큰해시가_null_또는_blank면_TOKEN_HASH_REQUIRED() {
            assertCode(() -> Session.create(USER, null, EXPIRES_AT, CREATED_AT),
                    SessionErrorCode.TOKEN_HASH_REQUIRED);
            assertCode(() -> Session.create(USER, " ", EXPIRES_AT, CREATED_AT),
                    SessionErrorCode.TOKEN_HASH_REQUIRED);
        }

        @Test
        void 토큰해시가_64자리_hex가_아니면_INVALID_TOKEN_HASH() {
            assertCode(() -> Session.create(USER, "short", EXPIRES_AT, CREATED_AT),
                    SessionErrorCode.INVALID_TOKEN_HASH);
            assertCode(() -> Session.create(USER, "g".repeat(64), EXPIRES_AT, CREATED_AT),
                    SessionErrorCode.INVALID_TOKEN_HASH);
        }

        @Test
        void 만료_시각이_null이면_EXPIRES_AT_REQUIRED() {
            assertCode(() -> Session.create(USER, VALID_HASH, null, CREATED_AT),
                    SessionErrorCode.EXPIRES_AT_REQUIRED);
        }

        @Test
        void 생성_시각이_null이면_CREATED_AT_REQUIRED() {
            assertCode(() -> Session.create(USER, VALID_HASH, EXPIRES_AT, null),
                    SessionErrorCode.CREATED_AT_REQUIRED);
        }

        @Test
        void 만료_시각이_생성_시각보다_이르면_EXPIRES_BEFORE_CREATED() {
            assertCode(() -> Session.create(USER, VALID_HASH, CREATED_AT.minusSeconds(1), CREATED_AT),
                    SessionErrorCode.EXPIRES_BEFORE_CREATED);
        }

        @Test
        void 만료_시각이_생성_시각과_같으면_EXPIRES_BEFORE_CREATED() {
            assertCode(() -> Session.create(USER, VALID_HASH, CREATED_AT, CREATED_AT),
                    SessionErrorCode.EXPIRES_BEFORE_CREATED);
        }
    }

    @Nested
    class revoke {

        private static final Instant REVOKED_AT = CREATED_AT.plus(Duration.ofDays(1)); // 강제 종료한 시각

        @Test
        void 강제_종료하면_revokedAt이_세팅된다() {
            Session session = newSession();

            session.revoke(REVOKED_AT);

            assertThat(session.getRevokedAt()).isEqualTo(REVOKED_AT);
        }

        @Test
        void 이미_종료된_세션을_다시_종료하면_ALREADY_REVOKED이고_기존_시각을_유지한다() {
            Session session = newSession();
            session.revoke(REVOKED_AT);

            assertCode(() -> session.revoke(REVOKED_AT.plusSeconds(60)), SessionErrorCode.ALREADY_REVOKED);
            assertThat(session.getRevokedAt()).isEqualTo(REVOKED_AT);
        }

        @Test
        void 시각이_null이면_REVOKED_AT_REQUIRED이고_종료되지_않는다() {
            Session session = newSession();

            assertCode(() -> session.revoke(null), SessionErrorCode.REVOKED_AT_REQUIRED);
            assertThat(session.getRevokedAt()).isNull();
        }

        @Test
        void 이미_만료된_세션도_강제_종료할_수_있다() {
            Session session = newSession();
            Instant afterExpiry = EXPIRES_AT.plusSeconds(1);

            session.revoke(afterExpiry);

            assertThat(session.getRevokedAt()).isEqualTo(afterExpiry);
        }
    }

    @Nested
    class isActive {

        @Test
        void 만료_전이고_종료되지_않았으면_유효하다() {
            assertThat(newSession().isActive(EXPIRES_AT.minusSeconds(1))).isTrue();
        }

        @Test
        void 만료_시각_정각에는_유효하지_않다() {
            assertThat(newSession().isActive(EXPIRES_AT)).isFalse();
        }

        @Test
        void 만료_후에는_유효하지_않다() {
            assertThat(newSession().isActive(EXPIRES_AT.plusSeconds(1))).isFalse();
        }

        @Test
        void 강제_종료되면_만료_전이어도_유효하지_않다() {
            Session session = newSession();
            session.revoke(CREATED_AT.plus(Duration.ofDays(1)));

            assertThat(session.isActive(CREATED_AT.plus(Duration.ofDays(2)))).isFalse();
        }

        @Test
        void 확인_시각이_null이면_CHECKED_AT_REQUIRED() {
            assertCode(() -> newSession().isActive(null), SessionErrorCode.CHECKED_AT_REQUIRED);
        }
    }

    private static Session newSession() {
        return Session.create(USER, VALID_HASH, EXPIRES_AT, CREATED_AT);
    }

    private void assertCode(Runnable action, SessionErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(SessionException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
