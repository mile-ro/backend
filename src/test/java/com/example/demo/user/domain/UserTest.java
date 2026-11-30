package com.example.demo.user.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.user.exception.UserErrorCode;
import com.example.demo.user.exception.UserException;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class UserTest {

    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");

    @Test
    void 이메일로_생성하면_필드가_세팅되고_verifiedAt은_null이다() {
        User user = User.create("a@b.com", null, NOW);

        assertThat(user.getEmail()).isEqualTo("a@b.com");
        assertThat(user.getKakaoId()).isNull();
        assertThat(user.getVerifiedAt()).isNull();
        assertThat(user.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void 카카오ID로_생성할_수_있다() {
        User user = User.create(null, 123L, NOW);

        assertThat(user.getKakaoId()).isEqualTo(123L);
        assertThat(user.getEmail()).isNull();
    }

    @Test
    void 이메일과_카카오ID가_모두_null이면_익명_사용자로_생성된다() {
        User user = User.create(null, null, NOW);

        assertThat(user.getEmail()).isNull();
        assertThat(user.getKakaoId()).isNull();
        assertThat(user.getVerifiedAt()).isNull();
    }

    @Test
    void 이메일_형식이_틀리면_INVALID_EMAIL() {
        assertCode(() -> User.create("not-an-email", null, NOW), UserErrorCode.INVALID_EMAIL);
    }

    @Test
    void 이메일이_빈_문자열이면_INVALID_EMAIL() {
        assertCode(() -> User.create(" ", null, NOW), UserErrorCode.INVALID_EMAIL);
    }

    @Test
    void 카카오ID가_0_이하이면_INVALID_KAKAO_ID() {
        assertCode(() -> User.create(null, 0L, NOW), UserErrorCode.INVALID_KAKAO_ID);
        assertCode(() -> User.create(null, -1L, NOW), UserErrorCode.INVALID_KAKAO_ID);
    }

    @Test
    void now가_null이면_CREATED_AT_REQUIRED() {
        assertCode(() -> User.create("a@b.com", null, null), UserErrorCode.CREATED_AT_REQUIRED);
    }

    private void assertCode(Runnable action, UserErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(UserException.class)
                .extracting(e -> ((UserException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
