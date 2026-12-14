package com.example.demo.milemap.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.milemap.domain.LandmarkLayout;
import com.example.demo.milemap.domain.LandmarkLayout.Placement;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.exception.MileMapErrorCode;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import tools.jackson.databind.json.JsonMapper;

/** 진짜 DB로 주인만 배치를 읽고 쓸 수 있는지, 잘못된 값이 저장되지 않는지 확인한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, LandmarkLayoutService.class, LandmarkLayoutServiceDbTest.Json.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LandmarkLayoutServiceDbTest {

    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z");

    @TestConfiguration
    static class Json {
        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }

        @Bean
        com.example.demo.sigungu.SigunguCatalog sigunguCatalog() {
            return com.example.demo.sigungu.SigunguCatalog.fromClasspath();
        }
    }

    @Autowired LandmarkLayoutService service;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean Clock clock;

    private User owner;
    private User stranger;
    private MileMap map;

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(NOW);
        owner = users.save(User.create(null, null, NOW));
        stranger = users.save(User.create(null, null, NOW));
        map = mileMaps.save(MileMap.create(owner, MileMapKind.PERSONAL, "혜지", "11440",
                OpaqueTokens.hash(OpaqueTokens.generate()), OPENS_AT, NOW));
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM milemap_layouts");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void 저장한_배치를_주인이_다시_읽는다() {
        LandmarkLayout saved = new LandmarkLayout(
                Map.of("0", new Placement("11110", 3, 1), "2", new Placement("26350", null, 2)), List.of("0", "2"));
        service.save(map.getPublicId().toString(), owner.getId(), saved);

        LandmarkLayout read = service.get(map.getPublicId().toString(), owner.getId());

        assertThat(read.placements()).containsOnlyKeys("0", "2");
        assertThat(read.placements().get("0")).isEqualTo(new Placement("11110", 3, 1));
        assertThat(read.grown()).containsExactly("0", "2");
    }

    @Test
    void 저장한_적이_없으면_빈_배치다() {
        LandmarkLayout read = service.get(map.getPublicId().toString(), owner.getId());

        assertThat(read).isEqualTo(LandmarkLayout.EMPTY);
    }

    @Test
    void 주인이_아니면_읽기도_쓰기도_403이다() {
        String id = map.getPublicId().toString();
        assertThatThrownBy(() -> service.get(id, stranger.getId()))
                .isInstanceOfSatisfying(MileMapException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(MileMapErrorCode.NOT_MAILBOX_OWNER));
        assertThatThrownBy(() -> service.save(id, stranger.getId(), LandmarkLayout.EMPTY))
                .isInstanceOfSatisfying(MileMapException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(MileMapErrorCode.NOT_MAILBOX_OWNER));
    }

    @Test
    void 없는_마일맵은_404다() {
        assertThatThrownBy(() -> service.get(UUID.randomUUID().toString(), owner.getId()))
                .isInstanceOfSatisfying(MileMapException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(MileMapErrorCode.MAILBOX_NOT_FOUND));
    }

    @Test
    void 잘못된_값은_저장되지_않는다() {
        String id = map.getPublicId().toString();
        assertThatThrownBy(() -> service.save(id, owner.getId(),
                new LandmarkLayout(Map.of("9", new Placement("11110", 1, 0)), List.of())))
                .isInstanceOfSatisfying(MileMapException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(MileMapErrorCode.LANDMARK_LAYOUT_INVALID));
        assertThat(service.get(id, owner.getId())).isEqualTo(LandmarkLayout.EMPTY);
    }

    @Test
    void 없는_시군구_코드는_저장되지_않는다() {
        String id = map.getPublicId().toString();
        assertThatThrownBy(() -> service.save(id, owner.getId(),
                new LandmarkLayout(Map.of("0", new Placement("99999", 1, 0)), List.of())))
                .isInstanceOfSatisfying(MileMapException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(MileMapErrorCode.LANDMARK_LAYOUT_INVALID));
        assertThat(service.get(id, owner.getId())).isEqualTo(LandmarkLayout.EMPTY);
    }

    @Test
    void 첫_저장이_동시에_와도_둘_다_성공한다() throws Exception {
        String id = map.getPublicId().toString();
        var pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        var start = new java.util.concurrent.CountDownLatch(1);
        var calls = new java.util.ArrayList<java.util.concurrent.Future<LandmarkLayout>>();
        for (int i = 0; i < 8; i++) {
            LandmarkLayout layout = new LandmarkLayout(Map.of("0", new Placement("11110", i, 0)), List.of());
            calls.add(pool.submit(() -> {
                start.await();
                return service.save(id, owner.getId(), layout);
            }));
        }
        start.countDown();
        for (var call : calls) call.get(); // 하나라도 예외면 여기서 터진다
        pool.shutdown();

        assertThat(service.get(id, owner.getId()).placements()).containsOnlyKeys("0");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM milemap_layouts", Integer.class)).isEqualTo(1);
    }
}
