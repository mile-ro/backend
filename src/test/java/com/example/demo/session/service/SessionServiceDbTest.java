package com.example.demo.session.service;

import static com.example.demo.session.exception.SessionErrorCode.NO_SESSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.token.OpaqueTokens;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 실제 DB(Postgres 컨테이너)에서 번호 발급, FK, 해시 조회까지 확인한다.
 * 테스트를 감싸는 트랜잭션을 꺼서 서비스의 트랜잭션이 실제로 커밋되게 하고, 저장된 행은 SQL로 직접 읽는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, SessionService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SessionServiceDbTest {

    private static final Instant NOW = Instant.parse("2026-12-02T00:00:00Z");

    @Autowired
    private SessionService sessionService;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void setUp() {
        timeIs(NOW);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM sessions");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void 반환된_사용자_번호는_users에_저장된_번호와_같다() {
        SessionStart result = sessionService.start(null);

        Long savedId = jdbc.queryForObject("SELECT user_id FROM users", Long.class);
        assertThat(result.userId()).isNotNull().isEqualTo(savedId);
        assertThat(result.issued().userId()).isEqualTo(savedId);
    }

    @Test
    void 저장된_세션은_방금_만든_사용자를_가리키고_토큰은_해시다() {
        IssuedSession issued = sessionService.start(null).issued();

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM sessions");
        assertThat(row.get("user_id")).isEqualTo(issued.userId());
        assertThat(row.get("token_hash"))
                .isEqualTo(OpaqueTokens.hash(issued.rawToken()))
                .isNotEqualTo(issued.rawToken());
        assertThat(((Timestamp) row.get("expires_at")).toInstant()).isEqualTo(issued.expiresAt());
    }

    @Test
    void 사용자가_여럿이어도_토큰_주인의_번호를_돌려준다() {
        IssuedSession first = sessionService.start(null).issued();
        IssuedSession second = sessionService.start(null).issued();

        assertThat(first.userId()).isNotEqualTo(second.userId());
        assertThat(sessionService.authenticate(first.rawToken())).isEqualTo(first.userId());
        assertThat(sessionService.authenticate(second.rawToken())).isEqualTo(second.userId());
    }

    @Test
    void 같은_쿠키로_다시_시작하면_사용자가_늘지_않고_번호도_같다() {
        IssuedSession issued = sessionService.start(null).issued();

        SessionStart again = sessionService.start(issued.rawToken());

        assertThat(again.created()).isFalse();
        assertThat(again.userId()).isEqualTo(issued.userId());
        assertThat(count("users")).isEqualTo(1);
        assertThat(count("sessions")).isEqualTo(1);
    }

    @Test
    void 만료_1초_전이면_같은_사용자다() {
        IssuedSession issued = sessionService.start(null).issued();
        timeIs(issued.expiresAt().minusSeconds(1));

        assertThat(sessionService.start(issued.rawToken()).userId()).isEqualTo(issued.userId());
        assertThat(count("users")).isEqualTo(1);
    }

    @Test
    void 만료_시각_정각이면_새_사용자를_만든다() {
        IssuedSession issued = sessionService.start(null).issued();
        timeIs(issued.expiresAt());

        assertStartsAsNewUser(issued);
    }

    @Test
    void 만료_시각이_지났으면_새_사용자를_만든다() {
        IssuedSession issued = sessionService.start(null).issued();
        timeIs(issued.expiresAt().plusSeconds(1));

        assertStartsAsNewUser(issued);
    }

    @Test
    void 강제_종료된_세션이면_새_사용자를_만든다() {
        IssuedSession issued = sessionService.start(null).issued();
        jdbc.update("UPDATE sessions SET revoked_at = ?", Timestamp.from(NOW));

        assertStartsAsNewUser(issued);
    }

    @Test
    void 모르는_쿠키면_새_사용자를_만든다() {
        IssuedSession issued = sessionService.start(null).issued();

        SessionStart result = sessionService.start("unknown-token");

        assertThat(result.created()).isTrue();
        assertThat(result.userId()).isNotNull().isNotEqualTo(issued.userId());
        assertThat(count("users")).isEqualTo(2);
    }

    private void assertStartsAsNewUser(IssuedSession old) {
        assertThatThrownBy(() -> sessionService.authenticate(old.rawToken()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(NO_SESSION));

        SessionStart result = sessionService.start(old.rawToken());

        assertThat(result.created()).isTrue();
        assertThat(result.userId()).isNotNull().isNotEqualTo(old.userId());
        assertThat(sessionService.authenticate(result.issued().rawToken())).isEqualTo(result.userId());
        assertThat(count("users")).isEqualTo(2);
        assertThat(count("sessions")).isEqualTo(2);
    }

    private void timeIs(Instant now) {
        when(clock.instant()).thenReturn(now);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
