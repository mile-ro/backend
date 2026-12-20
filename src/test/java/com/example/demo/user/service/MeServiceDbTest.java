package com.example.demo.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 진짜 DB로 「내 마일맵」을 어떻게 고르는지 확인한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, MeService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MeServiceDbTest {

    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z");

    @Autowired MeService service;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired JdbcTemplate jdbc;

    private User hyeji;

    @BeforeEach
    void setUp() {
        hyeji = users.save(User.create(null, null, NOW));
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    private MileMap mapOf(User owner, MileMapKind kind) {
        return mileMaps.save(MileMap.create(owner, kind, "혜지", "11440",
                OpaqueTokens.hash(OpaqueTokens.generate()), OPENS_AT, NOW));
    }

    @Test
    void 처음_온_사람은_마일맵도_인증도_없다() {
        assertThat(service.me(hyeji.getId())).isEqualTo(new MeService.Me(null, null, false, null, false));
    }

    @Test
    void 내_마일맵이_있으면_공개_ID를_준다() {
        MileMap mine = mapOf(hyeji, MileMapKind.PERSONAL);

        MeService.Me me = service.me(hyeji.getId());

        assertThat(me.milemapId()).isEqualTo(mine.getPublicId());
        assertThat(me.milemapName()).isEqualTo(mine.getName()); // 마일맵이 있으면 이름도 반드시 있다(프론트 모달 문구가 기대는 약속)
        assertThat(me.hasMailbox()).isTrue();
    }

    @Test
    void 남의_마일맵은_내_것으로_보이지_않는다() {
        mapOf(users.save(User.create(null, null, NOW)), MileMapKind.PERSONAL);

        assertThat(service.me(hyeji.getId()).milemapId()).isNull();
    }

    @Test
    void 장소_우체통만_있으면_내_마일맵으로_치지_않는다() {
        mapOf(hyeji, MileMapKind.PLACE);

        assertThat(service.me(hyeji.getId())).isEqualTo(new MeService.Me(null, null, false, null, false));
    }

    @Test
    void 내_마일맵과_장소_우체통이_다_있으면_내_마일맵을_준다() {
        mapOf(hyeji, MileMapKind.PLACE);
        MileMap mine = mapOf(hyeji, MileMapKind.PERSONAL);

        assertThat(service.me(hyeji.getId()).milemapId()).isEqualTo(mine.getPublicId());
    }

    @Test
    void 이메일_인증을_마쳤으면_emailVerified() {
        jdbc.update("UPDATE users SET email = 'hyeji@example.com', verified_at = ? WHERE user_id = ?",
                java.sql.Timestamp.from(NOW), hyeji.getId());

        assertThat(service.me(hyeji.getId()).emailVerified()).isTrue();
    }

    @Test
    void 세션은_있는데_사용자가_없으면_처음_온_사람처럼_NO_SESSION() {
        assertThatThrownBy(() -> service.me(-1L))
                .isInstanceOf(SessionException.class)
                .extracting(e -> ((SessionException) e).getErrorCode())
                .isEqualTo(SessionErrorCode.NO_SESSION);
    }
}
