package com.example.demo.letter.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.reward.domain.RewardRules;
import com.example.demo.reward.service.RewardService;
import com.example.demo.delivery.domain.Delivery;
import com.example.demo.delivery.repository.DeliveryRepository;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.exception.LetterErrorCode;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.photo.PhotoReadUrls;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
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

/** 실제 Postgres에서 편지 열기의 권한·시간 판정과 first_opened_at 기록을 확인한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, LetterOpenService.class, RewardService.class, LetterOpenServiceDbTest.Json.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LetterOpenServiceDbTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z");

    @TestConfiguration
    static class Json {
        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }
    }

    @Autowired LetterOpenService service;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired LetterRepository letters;
    @Autowired DeliveryRepository deliveries;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean Clock clock;
    @MockitoBean LetterDataCipher cipher;
    @MockitoBean PhotoReadUrls photoUrls;

    private User owner;
    private User sender;
    private Long letterId;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW);
        when(cipher.decrypt(anyString())).thenReturn("{\"content\":\"메리 크리스마스\"}");
        when(photoUrls.urlOrNull(anyString())).thenAnswer(i -> "https://signed/" + i.getArgument(0));
        owner = users.save(User.create(null, null, NOW));
        sender = users.save(User.create(null, null, NOW));
        MileMap map = mileMaps.save(MileMap.create(owner, MileMapKind.PERSONAL, "혜지", "11440", "a".repeat(64), OPENS_AT, NOW));
        Letter letter = Letter.createMailbox(sender, "커비", map, "{\"design\":\"SOCK\"}",
                "{\"v\":1,\"kid\":\"k\",\"edk\":\"e\",\"iv\":\"i\",\"ct\":\"ENC\"}", NOW);
        letter.saveDraft(null, null, "11110", NOW);
        letter.sealMailbox(NOW);
        letter = letters.save(letter);
        deliveries.save(Delivery.create(letter, owner, "11440", OPENS_AT, NOW));
        letterId = letter.getId();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM reward_grants");
        jdbc.update("DELETE FROM deliveries");
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    private Instant firstOpenedAt() {
        Timestamp t = jdbc.queryForObject("SELECT first_opened_at FROM letters WHERE letter_id = ?", Timestamp.class, letterId);
        return t == null ? null : t.toInstant();
    }

    @Test
    void 도착한_뒤_주인이_열면_본문을_받고_first_opened_at이_남는다() {
        when(clock.instant()).thenReturn(OPENS_AT);

        LetterOpenService.Opened o = service.open(owner.getId(), letterId);

        assertThat(o.content()).isEqualTo("메리 크리스마스");
        assertThat(o.hanmadi()).isNull();
        assertThat(o.recipientName()).isEqualTo("혜지");
        assertThat(o.senderNickname()).isEqualTo("커비");
        assertThat(o.arrivalSigunguCode()).isEqualTo("11440");
        assertThat(o.departureSigunguCode()).isEqualTo("11110");
        assertThat(o.arrivedAt().toInstant()).isEqualTo(OPENS_AT);
        assertThat(o.departedAt().toInstant()).isEqualTo(NOW);
        assertThat(o.arrivedAt().toString()).isEqualTo("2026-12-25T00:00+09:00"); // KST 오프셋으로 나간다
        assertThat(o.departedAt().getOffset().getTotalSeconds()).isEqualTo(9 * 3600);
        assertThat(firstOpenedAt()).isEqualTo(OPENS_AT);
        // 첫 개봉이라 출발 지역의 종류 보상이 지급되고 기록이 남는다
        int kind = RewardRules.kindOf("11110");
        assertThat(o.rewardKind()).isEqualTo(kind);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reward_grants WHERE user_id = ? AND reward_kind = ?",
                Integer.class, owner.getId(), String.valueOf(kind))).isEqualTo(1);
    }

    @Test
    void 다시_열어도_200이고_first_opened_at은_그대로() {
        when(clock.instant()).thenReturn(OPENS_AT);
        service.open(owner.getId(), letterId);
        when(clock.instant()).thenReturn(OPENS_AT.plusSeconds(3600));

        LetterOpenService.Opened again = service.open(owner.getId(), letterId);

        assertThat(again.content()).isEqualTo("메리 크리스마스");
        assertThat(again.rewardKind()).isNull(); // 두 번째 개봉에는 보상이 없다
        assertThat(firstOpenedAt()).isEqualTo(OPENS_AT);
    }

    @Test
    void 도착_전이면_NOT_YET_ARRIVED이고_기록이_남지_않는다() {
        when(clock.instant()).thenReturn(OPENS_AT.minusSeconds(1));

        assertCode(() -> service.open(owner.getId(), letterId), LetterErrorCode.NOT_YET_ARRIVED);
        assertThat(firstOpenedAt()).isNull();
    }

    @Test
    void 주인이_아니면_NOT_RECIPIENT이고_쓴_사람도_못_연다() {
        when(clock.instant()).thenReturn(OPENS_AT);

        assertCode(() -> service.open(sender.getId(), letterId), LetterErrorCode.NOT_RECIPIENT);
        assertThat(firstOpenedAt()).isNull();
    }

    @Test
    void 배송이_없는_편지는_404() {
        assertCode(() -> service.open(owner.getId(), letterId + 999), LetterErrorCode.LETTER_NOT_FOUND);
    }

    private static void assertCode(Runnable call, LetterErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(LetterException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
