package com.example.demo.session.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.session.domain.Session;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.repository.SessionRepository;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class SessionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T00:00:00Z");

    private UserRepository userRepository;
    private SessionRepository sessionRepository;
    private SessionService sessionService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        sessionRepository = mock(SessionRepository.class);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(sessionRepository.save(any(Session.class))).thenAnswer(inv -> inv.getArgument(0));
        when(sessionRepository.findByTokenHash(any())).thenReturn(Optional.empty());
        sessionService = new SessionService(userRepository, sessionRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Nested
    class start {

        @Test
        void 쿠키가_없으면_익명_사용자를_만들고_90일짜리_세션을_발급한다() {
            SessionStart result = sessionService.start(null);

            assertThat(result.created()).isTrue();
            ArgumentCaptor<User> user = ArgumentCaptor.forClass(User.class);
            verify(userRepository).save(user.capture());
            assertThat(user.getValue().getEmail()).isNull();
            assertThat(user.getValue().getKakaoId()).isNull();
            assertThat(result.issued().expiresAt()).isEqualTo(NOW.plus(SessionService.SESSION_TTL));
        }

        @Test
        void DB에는_원문이_아니라_해시만_저장한다() {
            IssuedSession issued = sessionService.start(null).issued();

            ArgumentCaptor<Session> session = ArgumentCaptor.forClass(Session.class);
            verify(sessionRepository).save(session.capture());
            assertThat(session.getValue().getTokenHash())
                    .isEqualTo(OpaqueTokens.hash(issued.rawToken()))
                    .isNotEqualTo(issued.rawToken());
        }

        @Test
        void 유효한_쿠키가_있으면_새로_만들지_않고_그대로_쓴다() {
            User user = userWithId(42L);
            String token = givenSession(user, NOW.plusSeconds(60));

            SessionStart result = sessionService.start(token);

            assertThat(result.created()).isFalse();
            assertThat(result.issued()).isNull();
            assertThat(result.userId()).isEqualTo(42L);
            verify(userRepository, never()).save(any());
            verify(sessionRepository, never()).save(any());
        }

        @Test
        void 만료된_쿠키면_새_사용자로_다시_시작한다() {
            String token = givenSession(userWithId(42L), NOW, NOW.minusSeconds(120));

            assertThat(sessionService.start(token).created()).isTrue();
        }

        @Test
        void 모르는_쿠키면_새_사용자로_다시_시작한다() {
            assertThat(sessionService.start("no-such-token").created()).isTrue();
        }
    }

    @Nested
    class authenticate {

        @Test
        void 유효한_토큰이면_그_세션의_사용자_번호를_돌려준다() {
            String token = givenSession(userWithId(42L), NOW.plusSeconds(60));

            assertThat(sessionService.authenticate(token)).isEqualTo(42L);
        }

        @Test
        void 만료_시각_정각이면_INVALID_SESSION() {
            String token = givenSession(userWithId(42L), NOW, NOW.minusSeconds(120));

            assertInvalid(() -> sessionService.authenticate(token));
        }

        @Test
        void 강제_종료된_세션이면_INVALID_SESSION() {
            String token = givenSession(userWithId(42L), NOW.plusSeconds(60));
            sessionService.revoke(token);

            assertInvalid(() -> sessionService.authenticate(token));
        }

        @Test
        void 없는_토큰이나_빈_토큰이면_INVALID_SESSION() {
            assertInvalid(() -> sessionService.authenticate("no-such-token"));
            assertInvalid(() -> sessionService.authenticate(null));
            assertInvalid(() -> sessionService.authenticate(" "));
        }
    }

    @Nested
    class revoke {

        @Test
        void 유효한_세션을_종료한다() {
            String token = givenSession(userWithId(42L), NOW.plusSeconds(60));
            Session session = sessionRepository.findByTokenHash(OpaqueTokens.hash(token)).orElseThrow();

            sessionService.revoke(token);

            assertThat(session.getRevokedAt()).isEqualTo(NOW);
        }

        @Test
        void 이미_종료된_세션을_다시_종료해도_예외가_나지_않는다() {
            String token = givenSession(userWithId(42L), NOW.plusSeconds(60));

            sessionService.revoke(token);
            sessionService.revoke(token);
        }

        @Test
        void 빈_토큰이면_DB를_조회하지_않는다() {
            sessionService.revoke(null);

            verify(sessionRepository, never()).findByTokenHash(any());
        }
    }

    /** 실제로는 DB가 번호를 매기지만, mock이라 직접 넣는다. */
    private User userWithId(Long id) {
        User user = User.create(null, null, NOW.minusSeconds(3600));
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private String givenSession(User user, Instant expiresAt) {
        return givenSession(user, expiresAt, NOW);
    }

    private String givenSession(User user, Instant expiresAt, Instant createdAt) {
        String token = OpaqueTokens.generate();
        Session session = Session.create(user, OpaqueTokens.hash(token), expiresAt, createdAt);
        when(sessionRepository.findByTokenHash(OpaqueTokens.hash(token))).thenReturn(Optional.of(session));
        return token;
    }

    private void assertInvalid(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(SessionErrorCode.INVALID_SESSION);
    }
}
