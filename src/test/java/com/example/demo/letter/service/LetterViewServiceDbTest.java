package com.example.demo.letter.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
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
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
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

/** 실제 Postgres에서 「누가 무엇을 보는가」(쓴 사람 / 도착 전후 받는 사람 / 남)를 확인한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, LetterViewService.class, LetterViewServiceDbTest.Json.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LetterViewServiceDbTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z");

    @TestConfiguration
    static class Json {
        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }
    }

    @Autowired LetterViewService service;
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
    private User stranger;
    private Letter letter;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW);
        when(cipher.decrypt(anyString())).thenReturn(
                "{\"content\":\"메리 크리스마스\",\"photoKey\":\"letters/1/photo/a.jpg\",\"photoLayout\":{\"x\":1,\"y\":2,\"scale\":1}}");
        when(photoUrls.urlOrNull(anyString())).thenAnswer(i -> "https://signed/" + i.getArgument(0));
        owner = users.save(User.create(null, null, NOW));
        sender = users.save(User.create(null, null, NOW));
        stranger = users.save(User.create(null, null, NOW));
        MileMap map = mileMaps.save(MileMap.create(owner, MileMapKind.PERSONAL, "혜지", "11440", "a".repeat(64), OPENS_AT, NOW));
        letter = Letter.createMailbox(sender, "커비", map,
                "{\"design\":\"SOCK\",\"decoration\":{\"stickers\":[]},\"envelopeImageKey\":\"letters/1/envelope/e.png\"}",
                "{\"v\":1,\"kid\":\"k\",\"edk\":\"e\",\"iv\":\"i\",\"ct\":\"ENC\"}", NOW);
        letter.saveDraft(null, null, "11110", NOW);
        letter = letters.save(letter);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM deliveries");
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    private void sealAndDeliver() {
        letter.sealMailbox(NOW);
        letters.save(letter);
        deliveries.save(Delivery.create(letter, owner, "11440", OPENS_AT, NOW));
    }

    @Test
    void 쓴_사람은_본문과_사진을_본다() {
        LetterViewService.View v = service.view(sender.getId(), letter.getId());

        assertThat(v.content()).isEqualTo("메리 크리스마스");
        assertThat(v.senderNickname()).isEqualTo("커비");
        assertThat(v.envelopeDesign()).isEqualTo("SOCK");
        assertThat(v.envelopeImageUrl()).isEqualTo("https://signed/letters/1/envelope/e.png");
        assertThat(v.photo().url()).isEqualTo("https://signed/letters/1/photo/a.jpg");
        assertThat(v.departureSigunguCode()).isEqualTo("11110");
        assertThat(v.status().name()).isEqualTo("DRAFT");
        assertThat(v.sealedAt()).isNull();
    }

    @Test
    void 봉인_시각은_KST_오프셋으로_나간다() {
        sealAndDeliver();

        OffsetDateTime sealedAt = service.view(sender.getId(), letter.getId()).sealedAt();

        assertThat(sealedAt.toInstant()).isEqualTo(NOW);
        assertThat(sealedAt.getOffset().getTotalSeconds()).isEqualTo(9 * 3600);
    }

    @Test
    void 받는_사람은_도착_전엔_본문과_사진이_null() {
        sealAndDeliver();

        LetterViewService.View v = service.view(owner.getId(), letter.getId());

        assertThat(v.content()).isNull();
        assertThat(v.photo()).isNull();
        assertThat(v.senderNickname()).isEqualTo("커비");
    }

    @Test
    void 받는_사람은_도착_뒤에_본문과_사진을_본다() {
        sealAndDeliver();
        when(clock.instant()).thenReturn(OPENS_AT);

        LetterViewService.View v = service.view(owner.getId(), letter.getId());

        assertThat(v.content()).isEqualTo("메리 크리스마스");
        assertThat(v.photo().layout().get("scale").asInt()).isEqualTo(1);
    }

    @Test
    void 쓴_사람도_받는_사람도_아니면_403() {
        sealAndDeliver();
        when(clock.instant()).thenReturn(OPENS_AT);

        assertCode(() -> service.view(stranger.getId(), letter.getId()), LetterErrorCode.NOT_LETTER_OWNER);
    }

    @Test
    void 없는_편지는_404() {
        assertCode(() -> service.view(sender.getId(), 999_999L), LetterErrorCode.LETTER_NOT_FOUND);
    }

    @Test
    void 마일맵_없는_1대1_편지는_404() {
        Letter distance = letters.save(Letter.create(sender, "혜지", "한마디", null, null, NOW));

        assertCode(() -> service.view(sender.getId(), distance.getId()), LetterErrorCode.LETTER_NOT_FOUND);
    }

    private static void assertCode(Runnable call, LetterErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(LetterException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
