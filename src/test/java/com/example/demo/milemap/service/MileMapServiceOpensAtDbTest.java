package com.example.demo.milemap.service;

import static com.example.demo.milemap.exception.MileMapErrorCode.SEASON_CLOSED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.sigungu.SigunguCatalog;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 오픈 시각을 설정으로 바꾼 서버(MAP_OPENS_AT)에서 마일맵 만들기. 설정이 없을 때는 MileMapServiceDbTest. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, MileMapService.class, MileMapServiceOpensAtDbTest.Catalog.class})
@TestPropertySource(properties = "app.map.opens-at=2026-12-29T00:00:00+09:00")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MileMapServiceOpensAtDbTest {

    private static final Instant OPENS_AT = Instant.parse("2026-12-28T15:00:00Z"); // KST 12/29 00:00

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

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void 십이월_25일이_지나도_설정한_시각_직전까지_만들_수_있고_그_시각에_열린다() {
        service.create(userAt(OPENS_AT.minusSeconds(1)), "커비", "26410"); // KST 12/28 23:59:59

        assertThat(jdbc.queryForObject("SELECT opens_at FROM maps", Timestamp.class).toInstant()).isEqualTo(OPENS_AT);
    }

    @Test
    void 설정한_시각부터는_만들_수_없다() {
        Long userId = userAt(OPENS_AT);

        assertThatThrownBy(() -> service.create(userId, "커비", "26410")).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(SEASON_CLOSED));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM maps", Integer.class)).isZero();
    }

    @Test
    void 시간대가_없거나_모양이_틀린_시각이면_앱이_뜨지_않는다() {
        for (String bad : new String[] {"2026-12-29T00:00:00", "2026-12-29", "12/29"}) {
            assertThatThrownBy(() -> new MileMapService(null, null, null, clock, bad)).isInstanceOf(DateTimeParseException.class);
        }
    }

    private Long userAt(Instant now) {
        when(clock.instant()).thenReturn(now);
        return users.save(User.create(null, null, now)).getId();
    }
}
