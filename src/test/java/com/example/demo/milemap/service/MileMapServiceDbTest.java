package com.example.demo.milemap.service;

import static com.example.demo.milemap.exception.MileMapErrorCode.INVALID_LOCATION;
import static com.example.demo.milemap.exception.MileMapErrorCode.MAILBOX_ALREADY_EXISTS;
import static com.example.demo.milemap.exception.MileMapErrorCode.SEASON_CLOSED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.exception.ErrorCode;
import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.sigungu.SigunguCatalog;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 마일맵 만들기를 실제 DB(Postgres 컨테이너)에서 확인한다. 서비스 트랜잭션이 커밋되게 테스트 트랜잭션은 끄고 SQL로 읽는다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, MileMapService.class, MileMapServiceDbTest.Catalog.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MileMapServiceDbTest {

    private static final Instant DEC_4 = Instant.parse("2026-12-04T00:00:00Z");

    @TestConfiguration
    static class Catalog {
        @Bean
        SigunguCatalog catalog() {
            return SigunguCatalog.fromClasspath();
        }
    }

    @Autowired MileMapService service;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean Clock clock;

    private User user;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(DEC_4);
        user = users.save(User.create(null, null, DEC_4));
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void 만들면_12월_25일_0시_KST에_열리고_토큰은_해시만_저장한다() {
        MileMapService.Created c = service.create(user.getId(), "혜지", "11440");

        var row = jdbc.queryForMap("SELECT public_id::text AS pid, name, home_sigungu_code, kind, manage_token_hash, "
                + "opens_at, owner_user_id FROM maps");
        assertThat(row.get("pid")).isEqualTo(c.milemapId().toString());
        assertThat(row.get("name")).isEqualTo("혜지");
        assertThat(row.get("home_sigungu_code")).isEqualTo("11440");
        assertThat(row.get("kind")).isEqualTo("PERSONAL");
        assertThat(row.get("owner_user_id")).isEqualTo(user.getId());
        assertThat(((java.sql.Timestamp) row.get("opens_at")).toInstant()).isEqualTo(Instant.parse("2026-12-24T15:00:00Z"));
        assertThat(row.get("manage_token_hash")).isEqualTo(OpaqueTokens.hash(c.manageToken())).isNotEqualTo(c.manageToken());
    }

    @Test
    void 이미_내_마일맵이_있으면_MAILBOX_ALREADY_EXISTS() {
        service.create(user.getId(), "혜지", "11440");

        assertCode(() -> service.create(user.getId(), "또", "11440"), MAILBOX_ALREADY_EXISTS);
        assertThat(count()).isEqualTo(1);
    }

    @Test
    void 다른_사람은_각자_하나씩_만들_수_있다() {
        User other = users.save(User.create(null, null, DEC_4));

        service.create(user.getId(), "혜지", "11440");
        service.create(other.getId(), "철수", "11110");

        assertThat(count()).isEqualTo(2);
    }

    @Test
    void 없는_시군구_코드면_INVALID_LOCATION() {
        for (String bad : new String[] {"99999", "abc", null}) {
            assertCode(() -> service.create(user.getId(), "혜지", bad), INVALID_LOCATION);
        }
        assertThat(count()).isZero();
    }

    @Test
    void 이름이_20자를_넘으면_거절하고_저장하지_않는다() {
        assertThatThrownBy(() -> service.create(user.getId(), "가".repeat(21), "11440"))
                .isInstanceOf(BusinessException.class);
        assertThat(count()).isZero();
    }

    @Test
    void 십이월이_아니면_SEASON_CLOSED() {
        for (String day : new String[] {"2026-11-30T14:59:59Z", "2026-12-31T15:00:00Z"}) { // KST 11/30 23:59, 1/1 00:00
            when(clock.instant()).thenReturn(Instant.parse(day));
            assertCode(() -> service.create(user.getId(), "혜지", "11440"), SEASON_CLOSED);
        }
        assertThat(count()).isZero();
    }

    @Test
    void 십이월_25일_0시부터는_닫힌_마일맵이라_만들_수_없다() {
        when(clock.instant()).thenReturn(Instant.parse("2026-12-24T15:00:00Z")); // KST 12/25 00:00 = opens_at
        assertCode(() -> service.create(user.getId(), "혜지", "11440"), SEASON_CLOSED);
        when(clock.instant()).thenReturn(Instant.parse("2026-12-31T14:59:59Z")); // KST 12/31 23:59:59
        assertCode(() -> service.create(user.getId(), "혜지", "11440"), SEASON_CLOSED);
        assertThat(count()).isZero();
    }

    @Test
    void 십이월_24일_마지막_순간까지는_만들_수_있다() {
        when(clock.instant()).thenReturn(Instant.parse("2026-12-24T14:59:59Z")); // KST 12/24 23:59:59
        service.create(user.getId(), "혜지", "11440");
        assertThat(count()).isEqualTo(1);
    }

    @Test
    void KST_기준으로_십이월_첫날_0시부터_열려_있다() {
        when(clock.instant()).thenReturn(Instant.parse("2026-11-30T15:00:00Z")); // KST 12/1 00:00
        service.create(user.getId(), "혜지", "11440");
        assertThat(count()).isEqualTo(1);
    }

    private int count() {
        return jdbc.queryForObject("SELECT count(*) FROM maps", Integer.class);
    }

    private static void assertCode(Executable action, ErrorCode expected) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
