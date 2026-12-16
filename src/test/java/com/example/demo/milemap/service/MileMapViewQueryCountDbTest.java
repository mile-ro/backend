package com.example.demo.milemap.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.delivery.domain.Delivery;
import com.example.demo.delivery.repository.DeliveryRepository;
import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.photo.PhotoReadUrls;
import com.example.demo.sigungu.SigunguCatalog;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import jakarta.persistence.EntityManagerFactory;
import com.zaxxer.hikari.HikariDataSource;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import java.time.Clock;
import java.time.Instant;
import org.hibernate.SessionFactory;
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

/**
 * 마일맵 보기가 편지·마일맵이 늘어도 쿼리 수가 늘지 않는지(N+1이 없는지) 센다.
 * 트랜잭션 없이 도는 view()가 프록시 getId()에서 지연 로딩을 일으키지 않는지도 함께 확인된다(#82).
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, MileMapViewService.class, MileMapViewQueryCountDbTest.Json.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MileMapViewQueryCountDbTest {

    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z");

    @TestConfiguration
    static class Json {
        @Bean
        SigunguCatalog sigunguCatalog() {
            return SigunguCatalog.fromClasspath();
        }

        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }
    }

    @Autowired MileMapViewService service;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired LetterRepository letters;
    @Autowired DeliveryRepository deliveries;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;
    @Autowired DataSource dataSource;
    @MockitoBean Clock clock;
    @MockitoBean PhotoReadUrls photoReadUrls;

    private int seq;

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(NOW);
        given(photoReadUrls.urlOrNull(anyString())).willAnswer(i -> "https://s3/" + i.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM deliveries");
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    /** 주인 한 명의 마일맵에 편지 n통(봉인, 배송 포함)을 채운다. 반환: 마일맵과 주인. */
    private MileMap mapWith(int n) {
        User owner = users.save(User.create(null, null, NOW));
        MileMap map = mileMaps.save(MileMap.create(owner, MileMapKind.PERSONAL, "맵" + (++seq), "11440",
                OpaqueTokens.hash(OpaqueTokens.generate()), OPENS_AT, NOW));
        for (int i = 0; i < n; i++) {
            User friend = users.save(User.create(null, null, NOW));
            Letter letter = Letter.createMailbox(friend, "친구" + i, map, null, null, NOW);
            letter.sealDistance(OpaqueTokens.hash("share-" + (++seq)), NOW.plusSeconds(i));
            letter = letters.save(letter);
            jdbc.update("UPDATE letters SET envelope = ?::jsonb, departure_sigungu_code = '26350' WHERE letter_id = ?",
                    "{\"design\":\"SOCK\",\"envelopeImageKey\":\"img/" + i + "\"}", letter.getId());
            deliveries.save(Delivery.create(letter, owner, "11440", NOW, NOW));
        }
        return map;
    }

    private long statementsFor(MileMap map) {
        var stats = emf.unwrap(SessionFactory.class).getStatistics();
        long before = stats.getPrepareStatementCount();
        service.view(map.getPublicId().toString(), map.getOwner().getId());
        return stats.getPrepareStatementCount() - before;
    }

    @Test
    void 편지가_늘어도_쿼리_수는_같다() {
        MileMap small = mapWith(3);
        MileMap big = mapWith(300);

        long smallCount = statementsFor(small);
        long bigCount = statementsFor(big);

        System.out.println("QUERYCOUNT small(3)=" + smallCount + " big(300)=" + bigCount);
        assertThat(bigCount).isEqualTo(smallCount);
    }

    @Test
    void 마일맵이_여러_개여도_보기_한_번의_쿼리_수는_같다() {
        MileMap first = mapWith(5);
        long expected = statementsFor(first);
        for (int i = 0; i < 20; i++) {
            assertThat(statementsFor(mapWith(5))).isEqualTo(expected);
        }
        System.out.println("QUERYCOUNT 20maps x5 letters each=" + expected);
    }

    @Test
    void 핀을_만드는_동안에는_DB_커넥션을_쥐고_있지_않다() {
        MileMap map = mapWith(20);
        var pool = ((HikariDataSource) dataSource).getHikariPoolMXBean();
        List<Integer> activeWhileBuildingPins = new ArrayList<>();
        // 핀 만들기(toPin)에서 불리는 곳에서 그 순간 쓰고 있는 커넥션 수를 잰다
        given(photoReadUrls.urlOrNull(anyString())).willAnswer(i -> {
            activeWhileBuildingPins.add(pool.getActiveConnections());
            return "https://s3/" + i.getArgument(0);
        });

        service.view(map.getPublicId().toString(), map.getOwner().getId());

        assertThat(activeWhileBuildingPins).hasSize(20).containsOnly(0);
    }
}
