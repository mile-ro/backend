package com.example.demo.milemap.service;

import static com.example.demo.milemap.exception.MileMapErrorCode.INVALID_MANAGE_TOKEN;
import static com.example.demo.milemap.exception.MileMapErrorCode.MAILBOX_NOT_FOUND;
import static com.example.demo.milemap.exception.MileMapErrorCode.NOT_MAILBOX_OWNER;
import static com.example.demo.session.exception.SessionErrorCode.NO_SESSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.exception.ErrorCode;
import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.session.service.IssuedSession;
import com.example.demo.session.service.SessionService;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리 링크로 되찾기와 새로 받기를 실제 DB(Postgres 컨테이너)에서 확인한다.
 * 서비스의 트랜잭션이 실제로 커밋되게 테스트 트랜잭션을 끄고, 결과는 SQL로 직접 읽는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, SessionService.class, ManageLinkService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ManageLinkServiceDbTest {

    private static final Instant NOW = Instant.parse("2026-12-04T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z");
    private static final String MANAGE_TOKEN = OpaqueTokens.generate();

    @Autowired
    private ManageLinkService manageLinkService;
    @Autowired
    private SessionService sessionService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MileMapRepository mileMapRepository;
    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private Clock clock;

    private User owner;
    private MileMap map;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW);
        owner = userRepository.save(User.create(null, null, NOW));
        map = mileMapRepository.save(MileMap.create(owner, MileMapKind.PERSONAL, "혜지", "11440",
                OpaqueTokens.hash(MANAGE_TOKEN), OPENS_AT, NOW));
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM sessions");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    @Nested
    class recover {

        @Test
        void 관리_토큰이_맞으면_새_사용자_없이_주인의_세션을_새로_준다() {
            RecoveredSession result = manageLinkService.recover(MANAGE_TOKEN);

            assertThat(result.milemapId()).isEqualTo(map.getPublicId());
            assertThat(result.issued().userId()).isEqualTo(owner.getId());
            assertThat(sessionService.authenticate(result.issued().rawToken())).isEqualTo(owner.getId());
            assertThat(count("users")).isEqualTo(1);
            assertThat(count("sessions")).isEqualTo(1);
        }

        @Test
        void 되찾아도_주인의_다른_세션은_그대로_둔다() {
            IssuedSession phone = sessionService.issueFor(owner);

            manageLinkService.recover(MANAGE_TOKEN);

            assertThat(sessionService.authenticate(phone.rawToken())).isEqualTo(owner.getId());
        }

        @Test
        void 모르는_토큰이나_빈_토큰이면_INVALID_MANAGE_TOKEN이고_세션을_만들지_않는다() {
            for (String bad : new String[] {null, "", " ", "unknown-token"}) {
                assertCode(() -> manageLinkService.recover(bad), INVALID_MANAGE_TOKEN);
            }
            assertThat(count("sessions")).isZero();
        }
    }

    @Nested
    class reissue {

        @Test
        void 새로_받으면_옛_토큰은_못_쓰고_새_토큰은_쓸_수_있다() {
            IssuedSession current = sessionService.issueFor(owner);

            String newToken = manageLinkService.reissue(map.getPublicId(), owner.getId(), current.rawToken());

            assertCode(() -> manageLinkService.recover(MANAGE_TOKEN), INVALID_MANAGE_TOKEN);
            assertThat(manageLinkService.recover(newToken).milemapId()).isEqualTo(map.getPublicId());
        }

        @Test
        void DB에는_새_토큰의_원문이_아니라_해시만_저장한다() {
            IssuedSession current = sessionService.issueFor(owner);

            String newToken = manageLinkService.reissue(map.getPublicId(), owner.getId(), current.rawToken());

            assertThat(manageTokenHashInDb())
                    .isEqualTo(OpaqueTokens.hash(newToken))
                    .isNotEqualTo(newToken);
        }

        @Test
        void 지금_브라우저_세션만_남기고_주인의_다른_세션은_끊는다() {
            IssuedSession current = sessionService.issueFor(owner);
            IssuedSession leaked = sessionService.issueFor(owner); // 옛 링크로 다른 사람이 받아 간 세션

            manageLinkService.reissue(map.getPublicId(), owner.getId(), current.rawToken());

            assertThat(sessionService.authenticate(current.rawToken())).isEqualTo(owner.getId());
            assertCode(() -> sessionService.authenticate(leaked.rawToken()), NO_SESSION);
        }

        @Test
        void 이미_끊긴_세션이_있어도_실패하지_않는다() {
            IssuedSession current = sessionService.issueFor(owner);
            IssuedSession old = sessionService.issueFor(owner);
            jdbc.update("UPDATE sessions SET revoked_at = ? WHERE token_hash = ?",
                    Timestamp.from(NOW), OpaqueTokens.hash(old.rawToken()));

            manageLinkService.reissue(map.getPublicId(), owner.getId(), current.rawToken());

            assertThat(sessionService.authenticate(current.rawToken())).isEqualTo(owner.getId());
        }

        @Test
        void 다른_사람의_세션은_건드리지_않는다() {
            IssuedSession current = sessionService.issueFor(owner);
            IssuedSession friend = sessionService.start(null).issued();

            manageLinkService.reissue(map.getPublicId(), owner.getId(), current.rawToken());

            assertThat(sessionService.authenticate(friend.rawToken())).isEqualTo(friend.userId());
        }

        @Test
        void 지금_세션_토큰이_비었으면_NO_SESSION이고_토큰도_세션도_그대로다() {
            IssuedSession phone = sessionService.issueFor(owner);

            for (String blank : new String[] {null, "", " "}) {
                assertCode(() -> manageLinkService.reissue(map.getPublicId(), owner.getId(), blank), NO_SESSION);
            }

            assertThat(manageTokenHashInDb()).isEqualTo(OpaqueTokens.hash(MANAGE_TOKEN));
            assertThat(sessionService.authenticate(phone.rawToken())).isEqualTo(owner.getId());
        }

        @Test
        void 주인이_아니면_NOT_MAILBOX_OWNER이고_토큰도_세션도_그대로다() {
            IssuedSession ownerSession = sessionService.issueFor(owner);
            IssuedSession friend = sessionService.start(null).issued();

            assertCode(() -> manageLinkService.reissue(map.getPublicId(), friend.userId(), friend.rawToken()),
                    NOT_MAILBOX_OWNER);

            assertThat(manageTokenHashInDb()).isEqualTo(OpaqueTokens.hash(MANAGE_TOKEN));
            assertThat(sessionService.authenticate(ownerSession.rawToken())).isEqualTo(owner.getId());
        }

        @Test
        void 없는_마일맵이면_MAILBOX_NOT_FOUND() {
            IssuedSession current = sessionService.issueFor(owner);

            assertCode(() -> manageLinkService.reissue(UUID.randomUUID(), owner.getId(), current.rawToken()),
                    MAILBOX_NOT_FOUND);
        }
    }

    private String manageTokenHashInDb() {
        return jdbc.queryForObject("SELECT manage_token_hash FROM maps", String.class);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private static void assertCode(Executable action, ErrorCode expected) {
        assertThatThrownBy(action::execute)
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
