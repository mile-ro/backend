package com.example.demo.milemap.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import com.example.demo.milemap.domain.MileMapStatus;
import com.example.demo.milemap.exception.MileMapErrorCode;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.milemap.service.MileMapViewService.Pin;
import com.example.demo.milemap.service.MileMapViewService.View;
import com.example.demo.photo.PhotoReadUrls;
import com.example.demo.sigungu.SigunguCatalog;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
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

/** 진짜 DB로 어떤 편지가 핀이 되는지, 주인과 친구가 무엇을 다르게 보는지, 상태가 맞게 나오는지 확인한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, MileMapViewService.class, MileMapViewServiceDbTest.Json.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MileMapViewServiceDbTest {

    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z"); // KST 12/25 00:00
    private static final Instant CLOSES_AT = Instant.parse("2026-12-31T15:00:00Z"); // KST 1/1 00:00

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
    @MockitoBean Clock clock;
    @MockitoBean PhotoReadUrls photoReadUrls;

    private User hyeji;
    private MileMap map;
    private int seq;

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(NOW);
        given(photoReadUrls.urlOrNull(anyString())).willAnswer(i -> "https://s3/" + i.getArgument(0));
        hyeji = users.save(User.create(null, null, NOW));
        map = mapOf(hyeji);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM deliveries");
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    private MileMap mapOf(User owner) {
        return mileMaps.save(MileMap.create(owner, MileMapKind.PERSONAL, "혜지", "11440",
                OpaqueTokens.hash(OpaqueTokens.generate()), OPENS_AT, NOW));
    }

    /** 친구 한 명이 이 마일맵에 편지를 남긴다. sealedAt이 null이면 초안으로 둔다. */
    private Letter letter(MileMap target, String nickname, String envelope, Instant sealedAt) {
        User friend = users.save(User.create(null, null, NOW));
        Letter letter = Letter.createMailbox(friend, nickname, target, null, null, NOW);
        if (sealedAt != null) letter.sealDistance(OpaqueTokens.hash("share-" + (++seq)), sealedAt);
        letter = letters.save(letter);
        jdbc.update("UPDATE letters SET envelope = ?::jsonb, departure_sigungu_code = '26350' WHERE letter_id = ?",
                envelope, letter.getId());
        return letter;
    }

    private Letter sealed(String nickname, Instant sealedAt) {
        return letter(map, nickname, "{\"design\":\"SOCK\"}", sealedAt);
    }

    private void set(String column, Instant at, Letter letter) {
        jdbc.update("UPDATE letters SET " + column + " = ? WHERE letter_id = ?", Timestamp.from(at), letter.getId());
    }

    private View view(Long viewer) {
        return service.view(map.getPublicId().toString(), viewer);
    }

    @Test
    void 봉인되고_숨기지_않은_편지만_봉인한_순서대로_핀이_된다() {
        Letter late = sealed("커비", NOW.minusSeconds(10));
        Letter early = sealed("소니", NOW.minusSeconds(20));
        letter(map, "우찬", "{\"design\":\"SOCK\"}", null);              // 쓰다 만 초안
        set("hidden_at", NOW, sealed("카일", NOW.minusSeconds(5)));      // 주인이 숨긴 편지
        letter(mapOf(users.save(User.create(null, null, NOW))), "테리", "{}", NOW); // 다른 마일맵

        View v = view(hyeji.getId());

        assertThat(v.letterCount()).isEqualTo(2);
        assertThat(v.pins()).extracting(Pin::letterId).containsExactly(early.getId(), late.getId());
        assertThat(v.pins()).extracting(Pin::senderNickname).containsExactly("소니", "커비");
    }

    @Test
    void 주인이면_편지_번호를_주고_친구나_쿠키_없는_사람에게는_주지_않는다() {
        Letter letter = sealed("커비", NOW);
        User friend = users.save(User.create(null, null, NOW));
        Long sender = letter.getSender().getId(); // 편지를 쓴 사람도 주인이 아니면 번호를 못 받는다

        assertThat(view(hyeji.getId()).isOwner()).isTrue();
        assertThat(view(hyeji.getId()).pins()).extracting(Pin::letterId).containsExactly(letter.getId());

        for (Long viewer : new Long[] {friend.getId(), sender, null}) {
            View v = view(viewer);
            assertThat(v.isOwner()).isFalse();
            assertThat(v.pins()).extracting(Pin::letterId).containsExactly((Long) null);
            assertThat(v.pins()).extracting(Pin::senderNickname).containsExactly("커비"); // 나머지는 똑같이 보인다
        }
    }

    @Test
    void 핀에는_봉투_모양_누끼_주소_출발_지역_KST_출발_시각이_담긴다() {
        letter(map, "커비", "{\"design\":\"SOCK\",\"envelopeImageKey\":\"letters/1/envelope/a.png\"}",
                Instant.parse("2026-12-03T12:10:00Z"));

        Pin pin = view(null).pins().getFirst();

        assertThat(pin.envelopeDesign()).isEqualTo("SOCK");
        assertThat(pin.envelopeImageUrl()).isEqualTo("https://s3/letters/1/envelope/a.png");
        assertThat(pin.departureSigunguCode()).isEqualTo("26350");
        // AssertJ는 OffsetDateTime을 시각으로만 비교해서, +09:00으로 나가는지는 문자열로 확인한다.
        assertThat(pin.departedAt()).hasToString("2026-12-03T21:10+09:00");
    }

    /** 이 편지가 arrivedAt에 도착하도록 배송을 만든다. 받는 사람은 주인(혜지)이다. */
    private void deliver(Letter letter, Instant arrivedAt) {
        deliveries.save(Delivery.create(letter, hyeji, "11440", arrivedAt, NOW));
    }

    @Test
    void 도착한_편지만_arrivedAt이_있고_가는_중이거나_배송이_없으면_null이다() {
        Letter arrived = sealed("커비", NOW.minusSeconds(30));
        Letter onTheWay = sealed("소니", NOW.minusSeconds(20));
        sealed("우찬", NOW.minusSeconds(10)); // 배송 기록 없음
        deliver(arrived, NOW);                 // 지금 막 도착(경계는 도착으로 본다)
        deliver(onTheWay, NOW.plusSeconds(1)); // 1초 뒤 도착

        for (Long viewer : new Long[] {hyeji.getId(), null}) {
            assertThat(view(viewer).pins()).extracting(p -> p.arrivedAt() == null ? null : p.arrivedAt().toString())
                    .containsExactly("2026-12-05T09:00+09:00", null, null); // KST 오프셋으로 나간다
        }
    }

    @Test
    void openedAt은_주인에게만_주고_안_열었으면_null이다() {
        Letter opened = sealed("커비", NOW.minusSeconds(20));
        sealed("소니", NOW.minusSeconds(10));
        set("first_opened_at", NOW, opened);

        assertThat(view(hyeji.getId()).pins()).extracting(p -> p.openedAt() == null ? null : p.openedAt().toString())
                .containsExactly("2026-12-05T09:00+09:00", null);
        assertThat(view(null).pins()).extracting(Pin::openedAt).containsOnlyNulls(); // 친구는 열람 여부를 모른다
    }

    @Test
    void 캐릭터_얼굴_주소는_보낸_본인에게만_주고_주인에게도_남의_것은_주지_않는다() {
        Letter mine = sealed("커비", NOW.minusSeconds(20));
        Letter other = sealed("소니", NOW.minusSeconds(10));
        sealed("우찬", NOW); // 얼굴을 안 넣은 편지
        jdbc.update("UPDATE letters SET character_face_key = 'letters/1/character-face/a.png' WHERE letter_id = ?", mine.getId());
        jdbc.update("UPDATE letters SET character_face_key = 'letters/2/character-face/b.png' WHERE letter_id = ?", other.getId());

        assertThat(view(mine.getSender().getId()).pins()).extracting(Pin::characterFaceUrl)
                .containsExactly("https://s3/letters/1/character-face/a.png", null, null);
        assertThat(view(hyeji.getId()).pins()).extracting(Pin::characterFaceUrl).containsOnlyNulls();
        assertThat(view(null).pins()).extracting(Pin::characterFaceUrl).containsOnlyNulls();
        // 캐시에 본인 주소가 남아 다음 사람에게 새지 않는다
        assertThat(view(null).pins()).extracting(Pin::characterFaceUrl).containsOnlyNulls();
    }

    @Test
    void 누끼가_없거나_봉투가_비었으면_모양과_주소는_null이다() {
        letter(map, "커비", "{\"design\":\"SOCK\"}", NOW);
        letter(map, "소니", "{}", NOW.plusSeconds(1));

        assertThat(view(null).pins()).extracting(Pin::envelopeImageUrl).containsExactly(null, null);
        assertThat(view(null).pins()).extracting(Pin::envelopeDesign).containsExactly("SOCK", null);
    }

    @Test
    void 봉인_시각이_같으면_먼저_쓴_편지가_앞이다() {
        Letter first = sealed("커비", NOW);
        Letter second = sealed("소니", NOW);

        assertThat(view(hyeji.getId()).pins()).extracting(Pin::letterId).containsExactly(first.getId(), second.getId());
    }

    @Test
    void 봉투_JSON_모양이_예상과_달라도_500이_아니라_그_칸만_null이다() {
        // envelope는 jsonb라 객체가 아닌 값도 들어갈 수 있다. 하나가 이상해도 지도 전체가 실패하면 안 된다.
        for (String odd : new String[] {"[]", "\"SOCK\"", "{\"design\":3,\"envelopeImageKey\":{}}", "{\"design\":null}"}) {
            letter(map, "커비" + (++seq), odd, NOW.plusSeconds(seq));
        }

        View v = view(null);

        assertThat(v.letterCount()).isEqualTo(4);
        assertThat(v.pins()).extracting(Pin::envelopeDesign).containsOnlyNulls();
        assertThat(v.pins()).extracting(Pin::envelopeImageUrl).containsOnlyNulls();
    }

    @Test
    void 봉투나_출발_지역이_비어도_핀은_보인다() {
        Letter letter = sealed("커비", NOW);
        jdbc.update("UPDATE letters SET envelope = NULL, departure_sigungu_code = NULL WHERE letter_id = ?", letter.getId());

        Pin pin = view(null).pins().getFirst();

        assertThat(pin.senderNickname()).isEqualTo("커비");
        assertThat(pin.envelopeDesign()).isNull();
        assertThat(pin.departureSigunguCode()).isNull();
    }

    @Test
    void 보기만_해서는_편지가_열린_것으로_바뀌지_않는다() {
        Letter letter = sealed("커비", NOW);
        given(clock.instant()).willReturn(OPENS_AT);

        view(hyeji.getId());
        view(hyeji.getId());

        assertThat(jdbc.queryForObject("SELECT first_opened_at FROM letters WHERE letter_id = ?", Timestamp.class,
                letter.getId())).isNull();
        assertThat(view(null).status()).isEqualTo(MileMapStatus.READY_TO_OPEN);
    }

    @Test
    void 마일맵_기본_정보는_그대로_준다() {
        View v = view(null);

        assertThat(v.milemapId()).isEqualTo(map.getPublicId());
        assertThat(v.name()).isEqualTo("혜지");
        assertThat(v.ownerSigunguCode()).isEqualTo("11440");
        assertThat(v.letterCount()).isZero();
        assertThat(v.pins()).isEmpty();
    }

    @Test
    void 날짜와_연_편지에_따라_상태가_바뀐다() {
        Letter a = sealed("커비", NOW);
        Letter b = sealed("소니", NOW);
        assertThat(view(null).status()).isEqualTo(MileMapStatus.COLLECTING);

        given(clock.instant()).willReturn(OPENS_AT);
        assertThat(view(null).status()).isEqualTo(MileMapStatus.READY_TO_OPEN);

        set("first_opened_at", OPENS_AT, a);
        assertThat(view(null).status()).isEqualTo(MileMapStatus.READY_TO_OPEN); // 하나 남음

        set("first_opened_at", OPENS_AT, b);
        assertThat(view(null).status()).isEqualTo(MileMapStatus.OPENED);

        given(clock.instant()).willReturn(CLOSES_AT);
        assertThat(view(null).status()).isEqualTo(MileMapStatus.CLOSED);
    }

    @Test
    void 숨긴_편지는_안_열어도_OPENED_판단에서_빠진다() {
        Letter opened = sealed("커비", NOW);
        set("first_opened_at", OPENS_AT, opened);
        set("hidden_at", NOW, sealed("소니", NOW)); // 숨겼고 안 열었음
        given(clock.instant()).willReturn(OPENS_AT);

        assertThat(view(null).status()).isEqualTo(MileMapStatus.OPENED);
    }

    @Test
    void 경계_시각_양쪽에서_상태가_바뀐다() {
        set("first_opened_at", OPENS_AT, sealed("커비", NOW));

        given(clock.instant()).willReturn(OPENS_AT.minusSeconds(1)); // KST 12/24 23:59:59
        assertThat(view(null).status()).isEqualTo(MileMapStatus.COLLECTING); // 이미 열었어도 오픈 전이면 모으는 중
        given(clock.instant()).willReturn(CLOSES_AT.minusSeconds(1)); // KST 12/31 23:59:59
        assertThat(view(null).status()).isEqualTo(MileMapStatus.OPENED);
    }

    @Test
    void 편지가_0통이면_오픈_뒤에도_READY_TO_OPEN이다() {
        given(clock.instant()).willReturn(OPENS_AT);

        View v = view(null);

        assertThat(v.status()).isEqualTo(MileMapStatus.READY_TO_OPEN);
        assertThat(v.letterCount()).isZero();
    }

    @Test
    void 없는_마일맵이나_UUID_모양이_아닌_ID면_404() {
        for (String id : new String[] {UUID.randomUUID().toString(), "not-a-uuid", "12", "", map.getId().toString()}) {
            assertThatThrownBy(() -> service.view(id, null))
                    .isInstanceOf(MileMapException.class)
                    .extracting("errorCode").isEqualTo(MileMapErrorCode.MAILBOX_NOT_FOUND);
        }
    }
}
