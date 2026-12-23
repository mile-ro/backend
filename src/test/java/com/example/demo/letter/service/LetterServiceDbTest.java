package com.example.demo.letter.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.exception.ErrorCode;
import com.example.demo.letter.exception.LetterErrorCode;
import com.example.demo.letter.domain.NicknamePool;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.JsonNode;

/**
 * 실제 Postgres에서 초안 생성·재사용·닉네임 풀 뽑기·닉네임 다시 뽑기와 에러 규칙을 확인한다.
 * 서비스의 트랜잭션이 실제로 커밋되도록 테스트 트랜잭션은 끄고, 저장된 행은 SQL로 직접 읽는다.
 * 암호화기는 가짜로 바꿔 「평문 본문이 암호화기를 거쳐 DB에 들어간다」만 본다(암호화 자체는 LetterDataCipherTest).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, LetterService.class, LetterServiceDbTest.Json.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LetterServiceDbTest {

    private static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");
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

    @Autowired LetterService service;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.example.demo.letter.repository.LetterRepository letters;
    @Autowired JsonMapper json;
    @Autowired org.springframework.transaction.PlatformTransactionManager txManager;
    @MockitoBean Clock clock;
    @MockitoBean LetterDataCipher cipher;
    @MockitoBean com.example.demo.photo.CharacterFaces characterFaces;
    @MockitoBean com.example.demo.photo.PhotoStorage photoStorage;

    private Long owner;
    private Long friend;
    private String mapId;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW);
        when(cipher.encrypt(anyString())).thenReturn("{\"v\":1,\"kid\":\"k\",\"edk\":\"e\",\"iv\":\"i\",\"ct\":\"ENC\"}");
        User ownerUser = users.save(User.create(null, null, NOW));
        owner = ownerUser.getId();
        friend = users.save(User.create(null, null, NOW)).getId();
        MileMap map = mileMaps.save(MileMap.create(ownerUser, MileMapKind.PERSONAL, "혜지", "11440",
                "a".repeat(64), OPENS_AT, NOW));
        mapId = map.getPublicId().toString();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM deliveries");
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void 새_초안은_닉네임_풀의_이름이고_본문은_암호화되어_저장된다() {
        LetterService.Draft draft = service.createDraft(friend, mapId, "SOCK", null, "혜지야 안녕");

        assertThat(draft.created()).isTrue();
        assertThat(draft.senderNickname()).isIn(NicknamePool.NAMES);
        verify(cipher).encrypt(contains("혜지야 안녕"));
        String letterData = jdbc.queryForObject(
                "SELECT letter_data::text FROM letters WHERE letter_id = ?", String.class, draft.letterId());
        assertThat(letterData).contains("\"v\": 1").doesNotContain("혜지야");
        String envelope = jdbc.queryForObject(
                "SELECT envelope::text FROM letters WHERE letter_id = ?", String.class, draft.letterId());
        assertThat(envelope).contains("SOCK");
    }

    @Test
    void 꾸미기_정보도_봉투에_저장된다() {
        LetterService.Draft draft = service.createDraft(friend, mapId, "SOCK",
                json.readTree("{\"sticker\":\"별똥별\"}"), null);

        String envelope = jdbc.queryForObject(
                "SELECT envelope::text FROM letters WHERE letter_id = ?", String.class, draft.letterId());
        assertThat(envelope).contains("SOCK").contains("decoration").contains("별똥별");
    }

    @Test
    void 남의_1대1_편지는_403이고_내_1대1_편지는_404다_소유_검사가_먼저() {
        User sender = users.findById(friend).orElseThrow();
        Long distanceLetter = letters.save(com.example.demo.letter.domain.Letter.create(
                sender, "혜지", "한마디", null, null, NOW)).getId();

        assertCode(() -> service.saveDraft(owner, distanceLetter, patch("본문", null, null, null)), LetterErrorCode.NOT_LETTER_OWNER);
        assertCode(() -> service.rerollNickname(owner, distanceLetter), LetterErrorCode.NOT_LETTER_OWNER);
        assertCode(() -> service.saveDraft(friend, distanceLetter, patch("본문", null, null, null)), LetterErrorCode.LETTER_NOT_FOUND);
        assertCode(() -> service.rerollNickname(friend, distanceLetter), LetterErrorCode.LETTER_NOT_FOUND);
    }

    @Test
    void 마일맵이_없는_1대1_편지의_닉네임은_바꿀_수_없다() {
        User sender = users.findById(friend).orElseThrow();
        Long distanceLetter = letters.save(com.example.demo.letter.domain.Letter.create(
                sender, "혜지", "한마디", null, null, NOW)).getId();

        assertCode(() -> service.rerollNickname(friend, distanceLetter), LetterErrorCode.LETTER_NOT_FOUND);
    }

    @Test
    void 본문이_없으면_letter_data는_null이다() {
        LetterService.Draft draft = service.createDraft(friend, mapId, null, null, null);

        assertThat(jdbc.queryForObject("SELECT letter_data IS NULL AND envelope IS NULL FROM letters WHERE letter_id = ?",
                Boolean.class, draft.letterId())).isTrue();
    }

    @Test
    void 쓰던_초안이_있으면_새로_만들지_않고_그대로_돌려준다() {
        LetterService.Draft first = service.createDraft(friend, mapId, null, null, null);

        LetterService.Draft again = service.createDraft(friend, mapId, null, null, null);

        assertThat(again.created()).isFalse();
        assertThat(again.letterId()).isEqualTo(first.letterId());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class)).isEqualTo(1);
    }

    @Test
    void 같은_마일맵에서_닉네임은_겹치지_않는다() {
        Set<String> names = new HashSet<>();
        for (int i = 0; i < 6; i++) {
            Long sender = users.save(User.create(null, null, NOW)).getId();
            names.add(service.createDraft(sender, mapId, null, null, null).senderNickname());
        }

        assertThat(names).hasSize(6).allMatch(NicknamePool.NAMES::contains);
    }

    @Test
    void 닉네임을_다시_뽑으면_다른_이름이_바로_저장된다() {
        LetterService.Draft mine = service.createDraft(friend, mapId, null, null, null);

        String nickname = service.rerollNickname(friend, mine.letterId());

        assertThat(nickname).isIn(NicknamePool.NAMES).isNotEqualTo(mine.senderNickname());
        assertThat(jdbc.queryForObject("SELECT sender_nickname FROM letters WHERE letter_id = ?",
                String.class, mine.letterId())).isEqualTo(nickname);
    }

    @Test
    void 남의_편지_닉네임은_바꿀_수_없다() {
        LetterService.Draft mine = service.createDraft(friend, mapId, null, null, null);

        assertCode(() -> service.rerollNickname(owner, mine.letterId()), LetterErrorCode.NOT_LETTER_OWNER);
    }

    @Test
    void 없는_편지의_닉네임은_LETTER_NOT_FOUND() {
        assertCode(() -> service.rerollNickname(friend, 999_999L), LetterErrorCode.LETTER_NOT_FOUND);
    }

    @Test
    void 봉인된_편지의_닉네임은_바꿀_수_없다() {
        LetterService.Draft mine = service.createDraft(friend, mapId, null, null, null);
        jdbc.update("UPDATE letters SET status = 'SEALED', sealed_at = now() WHERE letter_id = ?", mine.letterId());

        assertCode(() -> service.rerollNickname(friend, mine.letterId()), LetterErrorCode.ALREADY_SEALED);
    }

    @Test
    void 열리는_시각_직전까지는_닉네임을_뽑을_수_있고_정각부터는_MAILBOX_CLOSED() {
        Long id = draft();

        when(clock.instant()).thenReturn(OPENS_AT.minusNanos(1));
        assertThat(service.rerollNickname(friend, id)).isIn(NicknamePool.NAMES);
        String before = column("sender_nickname", id);

        when(clock.instant()).thenReturn(OPENS_AT);
        assertCode(() -> service.rerollNickname(friend, id), LetterErrorCode.MAILBOX_CLOSED);
        when(clock.instant()).thenReturn(OPENS_AT.plusSeconds(1));
        assertCode(() -> service.rerollNickname(friend, id), LetterErrorCode.MAILBOX_CLOSED);

        assertThat(column("sender_nickname", id)).isEqualTo(before);
    }

    @Test
    void 봉인됐고_닫히기까지_했으면_ALREADY_SEALED가_먼저다() {
        Long id = draft();
        jdbc.update("UPDATE letters SET status = 'SEALED', sealed_at = now() WHERE letter_id = ?", id);
        when(clock.instant()).thenReturn(OPENS_AT);

        assertCode(() -> service.rerollNickname(friend, id), LetterErrorCode.ALREADY_SEALED);
    }

    @Test
    void 닫힌_뒤에도_남의_편지는_NOT_LETTER_OWNER가_먼저다() {
        Long id = draft();
        when(clock.instant()).thenReturn(OPENS_AT);

        assertCode(() -> service.rerollNickname(owner, id), LetterErrorCode.NOT_LETTER_OWNER);
    }

    @Test
    void milemapId가_없으면_DISTANCE_LETTER_CLOSED() {
        assertCode(() -> service.createDraft(friend, null, null, null, null), LetterErrorCode.DISTANCE_LETTER_CLOSED);
    }

    @Test
    void 없는_마일맵이면_MAILBOX_NOT_FOUND() {
        assertCode(() -> service.createDraft(friend, UUID.randomUUID().toString(), null, null, null),
                LetterErrorCode.MAILBOX_NOT_FOUND);
        assertCode(() -> service.createDraft(friend, "not-a-uuid", null, null, null),
                LetterErrorCode.MAILBOX_NOT_FOUND);
    }

    @Test
    void 주인이_자기_마일맵에_쓰면_MAILBOX_OWNER_CANNOT_WRITE이고_초안이_남지_않는다() {
        assertCode(() -> service.createDraft(owner, mapId, null, null, "본문"), LetterErrorCode.MAILBOX_OWNER_CANNOT_WRITE);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class)).isZero();
    }

    @Test
    void 주인도_다른_사람의_마일맵에는_쓸_수_있다() {
        MileMap others = mileMaps.save(MileMap.create(users.getReferenceById(friend), MileMapKind.PLACE, "친구맵", "11440",
                "e".repeat(64), OPENS_AT, NOW));

        LetterService.Draft d = service.createDraft(owner, others.getPublicId().toString(), null, null, null);

        assertThat(d.created()).isTrue();
    }

    @Test
    void 주인이_닫힌_마일맵에_쓰면_닫힘보다_주인_규칙이_먼저다() {
        when(clock.instant()).thenReturn(OPENS_AT);

        assertCode(() -> service.createDraft(owner, mapId, null, null, null), LetterErrorCode.MAILBOX_OWNER_CANNOT_WRITE);
    }

    @Test
    void 열리는_시각이_되면_MAILBOX_CLOSED() {
        when(clock.instant()).thenReturn(OPENS_AT);

        assertCode(() -> service.createDraft(friend, mapId, null, null, null), LetterErrorCode.MAILBOX_CLOSED);
        assertThat(List.of(jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class))).containsExactly(0);
    }

    @Test
    void 풀_25개를_다_쓰면_같은_이름이_다시_나와도_막히지_않는다() {
        for (int i = 0; i < 26; i++) {
            Long sender = users.save(User.create(null, null, NOW)).getId();
            assertThat(service.createDraft(sender, mapId, null, null, null).created()).isTrue();
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class)).isEqualTo(26);
        assertThat(jdbc.queryForList("SELECT DISTINCT sender_nickname FROM letters", String.class))
                .hasSize(25).allMatch(NicknamePool.NAMES::contains);
    }

    @Test
    void 풀을_다_쓴_마일맵에서도_다시_뽑으면_지금과_다른_이름이다() {
        Long mineId = null;
        for (int i = 0; i < 25; i++) {
            Long sender = i == 0 ? friend : users.save(User.create(null, null, NOW)).getId();
            LetterService.Draft d = service.createDraft(sender, mapId, null, null, null);
            if (i == 0) mineId = d.letterId();
        }

        String before = jdbc.queryForObject("SELECT sender_nickname FROM letters WHERE letter_id = ?", String.class, mineId);
        for (int i = 0; i < 40; i++) {
            String after = service.rerollNickname(friend, mineId);
            assertThat(after).isIn(NicknamePool.NAMES).isNotEqualTo(before);
            before = after;
        }
    }

    @Test
    void 같은_사용자가_동시에_여러_번_불러도_초안은_하나만_생긴다() throws Exception {
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<LetterService.Draft>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                start.await();
                return service.createDraft(friend, mapId, null, null, null);
            }));
        }
        start.countDown();
        List<LetterService.Draft> drafts = new ArrayList<>();
        for (Future<LetterService.Draft> f : results) drafts.add(f.get());
        pool.shutdown();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class)).isEqualTo(1);
        assertThat(drafts.stream().map(LetterService.Draft::letterId).distinct()).hasSize(1);
        assertThat(drafts.stream().filter(LetterService.Draft::created)).hasSize(1);
    }

    @Test
    void 관리자가_지운_초안은_다시_주지_않고_새_초안을_만든다() {
        LetterService.Draft first = service.createDraft(friend, mapId, null, null, null);
        jdbc.update("UPDATE letters SET deleted = true WHERE letter_id = ?", first.letterId());

        LetterService.Draft second = service.createDraft(friend, mapId, null, null, null);

        assertThat(second.created()).isTrue();
        assertThat(second.letterId()).isNotEqualTo(first.letterId());
        assertThatThrownBy(() -> service.rerollNickname(friend, first.letterId())) // 지운 편지는 편집도 404
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(LetterErrorCode.LETTER_NOT_FOUND);
    }

    @Test
    void 봉인한_뒤에는_같은_마일맵에_새_편지를_쓸_수_없다() {
        LetterService.Draft first = service.createDraft(friend, mapId, null, null, null);
        jdbc.update("UPDATE letters SET status = 'SEALED', sealed_at = now() WHERE letter_id = ?", first.letterId());

        assertThatThrownBy(() -> service.createDraft(friend, mapId, null, null, null))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(LetterErrorCode.ALREADY_WROTE);
    }

    @Test
    void 봉투_꾸미기는_객체이고_16KB_이하일_때만_받는다() {
        JsonMapper m = JsonMapper.builder().build();
        JsonNode array = m.readTree("[1,2]");
        JsonNode string = m.readTree("\"x\"");
        JsonNode number = m.readTree("5");
        JsonNode tooBig = m.readTree("{\"stickers\":\"" + "a".repeat(17_000) + "\"}");
        for (JsonNode bad : List.of(array, string, number, tooBig)) {
            assertCode(() -> service.createDraft(friend, mapId, null, bad, null), LetterErrorCode.INVALID_ENVELOPE_DECORATION);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class)).isZero();

        JsonNode ok = m.readTree("{\"stickers\":[{\"key\":\"star\",\"x\":0.4,\"y\":0.2}]}");
        assertThat(service.createDraft(friend, mapId, "SOCK", ok, null).created()).isTrue();
    }

    @Test
    void 봉투_꾸미기가_JSON_null이면_없는_것으로_본다() {
        JsonNode nullNode = JsonMapper.builder().build().readTree("null");

        LetterService.Draft d = service.createDraft(friend, mapId, null, nullNode, null);

        assertThat(jdbc.queryForObject("SELECT envelope IS NULL FROM letters WHERE letter_id = ?", Boolean.class, d.letterId())).isTrue();
    }

    // ---- PATCH 임시 저장 ----

    private static LetterService.Patch patch(String content, String design, String key, String sigungu) {
        return new LetterService.Patch(content, null, design, null, key, sigungu);
    }

    private Long fullDraft() {
        Long id = draft();
        when(cipher.decrypt(anyString())).thenReturn("{\"content\":\"본문\"}");
        service.saveDraft(friend, id, patch("본문", null, null, "11110"));
        return id;
    }

    @Test
    void 규칙_전에_만들어_둔_초안이_있어도_두_번째_편지는_못_보낸다() {
        Long sealed = fullDraft();
        service.seal(friend, sealed);
        // 배포 전에는 봉인 뒤 새 초안을 만들 수 있었다: 「봉인한 편지 + 초안」이 남아 있는 사람
        Long legacy = jdbc.queryForObject("""
                INSERT INTO letters (sender_id, sender_nickname, letter_data, departure_sigungu_code, status, type, map_id, created_at, updated_at)
                SELECT sender_id, '다른이름', letter_data, departure_sigungu_code, 'DRAFT', type, map_id, now(), now()
                FROM letters WHERE letter_id = ? RETURNING letter_id""", Long.class, sealed);

        assertCode(() -> service.createDraft(friend, mapId, null, null, null), LetterErrorCode.ALREADY_WROTE);
        assertCode(() -> service.seal(friend, legacy), LetterErrorCode.ALREADY_WROTE);
        assertThat(column("status", legacy)).isEqualTo("DRAFT");
    }

    @Test
    void 관리자가_되돌리는_중에_봉인하면_기다렸다가_ALREADY_WROTE() throws Exception {
        Long id = fullDraft();
        Long mapPk = jdbc.queryForObject("SELECT map_id FROM letters WHERE letter_id = ?", Long.class, id);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // 관리자 되돌리기: 같은 잠금을 잡고, 지웠던 봉인 편지를 되살린다(새 봉인 편지 행으로 흉내)
            Future<?> restoring = pool.submit(() -> new TransactionTemplate(txManager).executeWithoutResult(s -> {
                letters.lockOneLetter(friend, mapPk);
                locked.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                jdbc.update("""
                        INSERT INTO letters (sender_id, sender_nickname, letter_data, departure_sigungu_code, status, sealed_at, type, map_id, created_at, updated_at)
                        SELECT sender_id, '되돌림', letter_data, departure_sigungu_code, 'SEALED', now(), type, map_id, now(), now()
                        FROM letters WHERE letter_id = ?""", id);
            }));
            assertThat(locked.await(5, java.util.concurrent.TimeUnit.SECONDS)).as("선행 작업이 잠금을 잡았다").isTrue();
            Future<?> sealing = pool.submit(() -> service.seal(friend, id));
            awaitAdvisoryLockWaiter();
            assertThat(sealing.isDone()).as("봉인은 되돌리기가 끝날 때까지 기다린다").isFalse();

            release.countDown();
            restoring.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertThatThrownBy(() -> sealing.get(5, java.util.concurrent.TimeUnit.SECONDS))
                    .extracting(e -> ((BusinessException) e.getCause()).getErrorCode()).isEqualTo(LetterErrorCode.ALREADY_WROTE);
            assertThat(column("status", id)).isEqualTo("DRAFT");
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void 봉인하면_SEALED가_되고_마일맵_주인에게_가는_배송이_한_줄_생긴다() {
        Long id = fullDraft();

        service.seal(friend, id);

        assertThat(column("status", id)).isEqualTo("SEALED");
        assertThat(jdbc.queryForObject("SELECT sealed_at IS NOT NULL AND share_token_hash IS NULL FROM letters WHERE letter_id = ?",
                Boolean.class, id)).isTrue();
        var row = jdbc.queryForMap("SELECT recipient_user_id, arrival_sigungu_code, arrived_at FROM deliveries WHERE letter_id = ?", id);
        assertThat(row.get("recipient_user_id")).isEqualTo(owner);
        assertThat(row.get("arrival_sigungu_code").toString().trim()).isEqualTo("11440");
        assertThat(((java.sql.Timestamp) row.get("arrived_at")).toInstant()).isEqualTo(OPENS_AT);
    }

    @Test
    void 봉인_뒤에는_다시_봉인도_임시_저장도_ALREADY_SEALED() {
        Long id = fullDraft();
        service.seal(friend, id);

        assertCode(() -> service.seal(friend, id), LetterErrorCode.ALREADY_SEALED);
        assertCode(() -> service.saveDraft(friend, id, patch("고침", null, null, null)), LetterErrorCode.ALREADY_SEALED);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM deliveries", Integer.class)).isEqualTo(1);
    }

    @Test
    void 본문이나_출발_지역이_비면_MISSING_FIELDS이고_아무것도_바뀌지_않는다() {
        Long noData = draft();
        assertCode(() -> service.seal(friend, noData), LetterErrorCode.MISSING_FIELDS);

        when(cipher.decrypt(anyString())).thenReturn("{\"content\":\"본문\"}");
        service.saveDraft(friend, noData, patch("본문", null, null, null)); // 지역은 아직 없다
        assertCode(() -> service.seal(friend, noData), LetterErrorCode.MISSING_FIELDS);
        assertThat(column("status", noData)).isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM deliveries", Integer.class)).isZero();
    }

    @Test
    void 남의_편지와_없는_편지와_닫힌_뒤의_봉인은_거절된다() {
        Long id = fullDraft();

        assertCode(() -> service.seal(owner, id), LetterErrorCode.NOT_LETTER_OWNER);
        assertCode(() -> service.seal(friend, id + 999), LetterErrorCode.LETTER_NOT_FOUND);
        when(clock.instant()).thenReturn(OPENS_AT);
        assertCode(() -> service.seal(friend, id), LetterErrorCode.MAILBOX_CLOSED);
        assertThat(column("status", id)).isEqualTo("DRAFT");
    }

    private Long draft() {
        return service.createDraft(friend, mapId, "SOCK", null, null).letterId();
    }

    private String column(String col, Long id) {
        return jdbc.queryForObject("SELECT " + col + " FROM letters WHERE letter_id = ?", String.class, id);
    }

    private static final String KEY_UUID = "123e4567-e89b-12d3-a456-426614174000";

    private LetterService.Patch photoPatch(String key) {
        return new LetterService.Patch(null, null, null, null, null, null, key);
    }

    @Test
    void 내_편지_폴더의_사진_key는_S3_확인_뒤_letter_data에_들어간다() {
        Long id = draft();
        String key = "letters/" + id + "/photo/" + KEY_UUID + ".jpg";

        service.saveDraft(friend, id, photoPatch(key));

        verify(photoStorage).confirm(key);
        ArgumentCaptor<String> plain = ArgumentCaptor.forClass(String.class);
        verify(cipher).encrypt(plain.capture());
        assertThat(json.readTree(plain.getValue()).get("photoKey").asString()).isEqualTo(key);
    }

    @Test
    void 남의_편지_폴더나_엉뚱한_key는_INVALID_PHOTO_KEY이고_S3를_부르지_않는다() {
        Long id = draft();

        assertCode(() -> service.saveDraft(friend, id, photoPatch("letters/" + (id + 1) + "/photo/" + KEY_UUID + ".jpg")),
                com.example.demo.photo.exception.PhotoErrorCode.INVALID_PHOTO_KEY);
        assertCode(() -> service.saveDraft(friend, id, photoPatch("letters/" + id + "/envelope/" + KEY_UUID + ".png")),
                com.example.demo.photo.exception.PhotoErrorCode.INVALID_PHOTO_KEY);
        assertCode(() -> service.saveDraft(friend, id, photoPatch("../etc/passwd")),
                com.example.demo.photo.exception.PhotoErrorCode.INVALID_PHOTO_KEY);

        verify(photoStorage, never()).confirm(anyString());
        verify(cipher, never()).encrypt(anyString());
    }

    @Test
    void 올라가지_않은_사진은_PHOTO_NOT_UPLOADED이고_아무것도_저장되지_않는다() {
        Long id = draft();
        String key = "letters/" + id + "/photo/" + KEY_UUID + ".jpg";
        when(photoStorage.confirm(key)).thenThrow(new com.example.demo.photo.exception.PhotoException(
                com.example.demo.photo.exception.PhotoErrorCode.PHOTO_NOT_UPLOADED));

        assertCode(() -> service.saveDraft(friend, id, photoPatch(key)), com.example.demo.photo.exception.PhotoErrorCode.PHOTO_NOT_UPLOADED);

        assertThat(column("letter_data::text", id)).isNull();
    }

    @Test
    void 임시_저장은_보낸_칸만_바꾸고_나머지는_그대로_둔다() {
        Long id = draft();

        service.saveDraft(friend, id, patch(null, null, null, "11110"));

        assertThat(column("departure_sigungu_code", id)).isEqualTo("11110");
        assertThat(column("envelope::text", id)).contains("SOCK");
        assertThat(column("letter_data::text", id)).isNull();
        verify(cipher, never()).encrypt(anyString());
    }

    private static LetterService.Patch nicknamePatch(String nickname, String content) {
        return new LetterService.Patch(content, null, null, null, null, null, null, nickname);
    }

    @Test
    void 직접_적은_닉네임은_앞뒤_공백을_빼고_저장한다() {
        Long id = draft();

        service.saveDraft(friend, id, nicknamePatch("  산타할아버지 ", null));

        assertThat(column("sender_nickname", id)).isEqualTo("산타할아버지");
    }

    @Test
    void 닉네임_칸이_없으면_뽑힌_이름이_그대로다() {
        Long id = draft();
        String before = column("sender_nickname", id);

        service.saveDraft(friend, id, patch(null, null, null, "11110"));

        assertThat(column("sender_nickname", id)).isEqualTo(before);
    }

    @Test
    void 닉네임이_비었거나_10자를_넘거나_제어문자면_400이고_다른_칸도_저장하지_않는다() {
        Long id = draft();
        String before = column("sender_nickname", id);

        assertCode(() -> service.saveDraft(friend, id, nicknamePatch("   ", null)), LetterErrorCode.NICKNAME_REQUIRED);
        assertCode(() -> service.saveDraft(friend, id, nicknamePatch("", null)), LetterErrorCode.NICKNAME_REQUIRED);
        assertCode(() -> service.saveDraft(friend, id, nicknamePatch("가".repeat(11), null)), LetterErrorCode.NICKNAME_TOO_LONG);
        assertCode(() -> service.saveDraft(friend, id, nicknamePatch("산타\u0000", null)), LetterErrorCode.INVALID_NICKNAME);
        service.saveDraft(friend, id, nicknamePatch("가".repeat(10), null)); // 10자는 된다
        assertThat(column("sender_nickname", id)).isEqualTo("가".repeat(10));
        assertThat(before).isNotEqualTo("가".repeat(10));
    }

    @Test
    void 닉네임이_잘못되면_같이_보낸_본문과_지역과_오브제도_저장하지_않는다() {
        Long id = draft();
        String before = column("sender_nickname", id);

        assertCode(() -> service.saveDraft(friend, id,
                        new LetterService.Patch("같이 보낸 본문", null, "MILO_SANTA", null, null, "11110", null, "가".repeat(11))),
                LetterErrorCode.NICKNAME_TOO_LONG);

        assertThat(column("sender_nickname", id)).isEqualTo(before);
        assertThat(column("departure_sigungu_code", id)).isNull();
        assertThat(column("letter_data::text", id)).isNull();
        assertThat(column("envelope::text", id)).contains("SOCK").doesNotContain("MILO_SANTA");
        verify(cipher, never()).encrypt(anyString());
    }

    @Test
    void 봉인한_편지는_닉네임도_못_바꾼다() {
        Long id = fullDraft();
        service.seal(friend, id);

        assertCode(() -> service.saveDraft(friend, id, nicknamePatch("산타", null)), LetterErrorCode.ALREADY_SEALED);
    }

    @Test
    void 본문은_복호화한_기존_데이터에_병합해_다시_암호화한다() {
        Long id = draft();
        jdbc.update("UPDATE letters SET letter_data = '{\"v\":1,\"kid\":\"k\",\"edk\":\"e\",\"iv\":\"i\",\"ct\":\"OLD\"}'::jsonb WHERE letter_id = ?", id);
        when(cipher.decrypt(contains("OLD"))).thenReturn("{\"photoKey\":\"letters/1/photo/a.jpg\",\"content\":\"옛 본문\"}");

        service.saveDraft(friend, id, new LetterService.Patch("새 본문", json.readTree("{\"x\":0.1,\"y\":0.2,\"scale\":1}"),
                null, null, null, null));

        ArgumentCaptor<String> plain = ArgumentCaptor.forClass(String.class);
        verify(cipher).encrypt(plain.capture());
        assertThat(json.readTree(plain.getValue()).get("content").asString()).isEqualTo("새 본문");
        assertThat(plain.getValue()).contains("photoKey").contains("photoLayout").doesNotContain("옛 본문");
        assertThat(column("letter_data::text", id)).contains("ENC").doesNotContain("새 본문");
    }

    @Test
    void 봉투_칸은_평문에_병합되고_다른_칸은_유지된다() {
        Long id = draft();

        service.saveDraft(friend, id, new LetterService.Patch(null, null, null,
                json.readTree("{\"stickers\":[{\"key\":\"star\",\"x\":0.4,\"y\":0.2,\"scale\":1.2}]}"),
                "letters/" + id + "/envelope/a.png", null));

        JsonNode envelope = json.readTree(column("envelope::text", id));
        assertThat(envelope.get("design").asString()).isEqualTo("SOCK");
        assertThat(envelope.get("decoration").get("stickers").size()).isEqualTo(1);
        assertThat(envelope.get("envelopeImageKey").asString()).isEqualTo("letters/" + id + "/envelope/a.png");
    }

    @Test
    void 본문이_1000자를_넘으면_CONTENT_TOO_LONG이고_1000자는_된다() {
        Long id = draft();

        assertCode(() -> service.saveDraft(friend, id, patch("가".repeat(1001), null, null, null)), LetterErrorCode.CONTENT_TOO_LONG);
        service.saveDraft(friend, id, patch("가".repeat(1000), null, null, null));
        verify(cipher).encrypt(anyString());
    }

    @Test
    void 없는_출발_지역이면_INVALID_REGION() {
        Long id = draft();

        for (String bad : new String[] {"99999", "abc", ""}) {
            assertCode(() -> service.saveDraft(friend, id, patch(null, null, null, bad)), LetterErrorCode.INVALID_REGION);
        }
        assertThat(column("departure_sigungu_code", id)).isNull();
    }

    @Test
    void 봉투_모양이_틀리면_INVALID_ENVELOPE이고_아무것도_저장하지_않는다() {
        Long id = draft();
        String other = "letters/" + (id + 1) + "/envelope/a.png";
        for (String bad : new String[] {other, "letters/" + id + "/photo/a.jpg", "letters/" + id + "/envelope/", "letters/" + id + "/envelope/../x"}) {
            assertCode(() -> service.saveDraft(friend, id, patch("본문", null, bad, null)), LetterErrorCode.INVALID_ENVELOPE);
        }
        assertCode(() -> service.saveDraft(friend, id, patch(null, "a".repeat(31), null, null)), LetterErrorCode.INVALID_ENVELOPE);
        for (String badDecoration : new String[] {"[1]", "{\"stickers\":\"x\"}", "{\"stickers\":[{\"key\":\"s\"}]}",
                "{\"stickers\":[{\"key\":\"s\",\"x\":1,\"y\":1,\"scale\":\"big\"}]}"}) {
            assertCode(() -> service.saveDraft(friend, id, new LetterService.Patch(null, null, null, json.readTree(badDecoration), null, null)),
                    LetterErrorCode.INVALID_ENVELOPE);
        }
        assertThat(column("envelope::text", id)).doesNotContain("decoration").doesNotContain("envelopeImageKey");
        verify(cipher, never()).encrypt(anyString());
    }

    @Test
    void 사진_위치는_x_y_scale_숫자_객체여야_한다() {
        Long id = draft();
        for (String bad : new String[] {"[1]", "{\"x\":1,\"y\":2}", "{\"x\":\"1\",\"y\":2,\"scale\":1}"}) {
            assertCode(() -> service.saveDraft(friend, id, new LetterService.Patch(null, json.readTree(bad), null, null, null, null)),
                    LetterErrorCode.INVALID_PHOTO_LAYOUT);
        }
    }

    @Test
    void 남의_편지는_NOT_LETTER_OWNER_없는_편지는_LETTER_NOT_FOUND() {
        Long id = draft();

        assertCode(() -> service.saveDraft(owner, id, patch("본문", null, null, null)), LetterErrorCode.NOT_LETTER_OWNER);
        assertCode(() -> service.saveDraft(friend, id + 999, patch("본문", null, null, null)), LetterErrorCode.LETTER_NOT_FOUND);
    }

    @Test
    void 봉인된_편지는_ALREADY_SEALED이고_값_검증보다_먼저다() {
        Long id = draft();
        jdbc.update("UPDATE letters SET status = 'SEALED', sealed_at = now() WHERE letter_id = ?", id);

        assertCode(() -> service.saveDraft(friend, id, patch("본문", null, null, null)), LetterErrorCode.ALREADY_SEALED);
        assertCode(() -> service.saveDraft(friend, id, patch("가".repeat(2000), null, null, null)), LetterErrorCode.ALREADY_SEALED);
    }

    @Test
    void 열리는_시각이_지나면_임시_저장도_MAILBOX_CLOSED이고_아무것도_바뀌지_않는다() {
        Long id = draft();

        when(clock.instant()).thenReturn(OPENS_AT.minusSeconds(1));
        service.saveDraft(friend, id, patch(null, null, null, "11110")); // 마지막 순간까지는 저장된다
        when(clock.instant()).thenReturn(OPENS_AT);
        assertCode(() -> service.saveDraft(friend, id, patch(null, null, null, "11140")), LetterErrorCode.MAILBOX_CLOSED);
        assertCode(() -> service.saveDraft(friend, id, patch("가".repeat(2000), null, null, null)), LetterErrorCode.MAILBOX_CLOSED); // 값 검증보다 먼저

        assertThat(column("departure_sigungu_code", id)).isEqualTo("11110");
    }

    @Test
    void 마일맵이_없는_1대1_편지는_임시_저장_대상이_아니다() {
        User sender = users.findById(friend).orElseThrow();
        Long distanceLetter = letters.save(com.example.demo.letter.domain.Letter.create(sender, "혜지", "한마디", null, null, NOW)).getId();

        assertCode(() -> service.saveDraft(friend, distanceLetter, patch("본문", null, null, null)), LetterErrorCode.LETTER_NOT_FOUND);
    }

    @Test
    void 아무_칸도_안_보내면_저장된_값은_그대로다() {
        Long id = draft();

        service.saveDraft(friend, id, patch(null, null, null, null));

        assertThat(column("envelope::text", id)).contains("SOCK");
    }

    @Test
    void 봉투_값에_허용되지_않는_문자나_필드가_있으면_INVALID_ENVELOPE() {
        Long id = draft();
        String ok = "{\"key\":\"star\",\"x\":1,\"y\":1}";
        String[] badDecorations = {
                "{\"stickers\":[{\"key\":\"<script>\",\"x\":1,\"y\":1}]}",
                "{\"stickers\":[{\"key\":\"a\\u0000b\",\"x\":1,\"y\":1}]}",
                "{\"stickers\":[{\"key\":\"s\",\"x\":1,\"y\":1,\"onclick\":\"x\"}]}",
                "{\"stickers\":[{\"key\":\"s\",\"x\":1e999,\"y\":1}]}",
                "{\"stickers\":[" + (ok + ",").repeat(50) + ok + "]}", // 51개
                "{\"stickers\":[],\"html\":\"<b>\"}"};
        for (String bad : badDecorations) {
            assertCode(() -> service.saveDraft(friend, id, new LetterService.Patch(null, null, null, json.readTree(bad), null, null)),
                    LetterErrorCode.INVALID_ENVELOPE);
        }
        for (String design : new String[] {"<script>", "a\u0000b", "한글", "a b"}) {
            assertCode(() -> service.saveDraft(friend, id, patch(null, design, null, null)), LetterErrorCode.INVALID_ENVELOPE);
        }
        String prefix = "letters/" + id + "/envelope/";
        for (String key : new String[] {prefix + "a\u0000.png", prefix + "%2e%2e.png", prefix + "a/b.png", prefix + "a.svg",
                prefix + "a".repeat(100_000) + ".png"}) {
            assertCode(() -> service.saveDraft(friend, id, patch(null, null, key, null)), LetterErrorCode.INVALID_ENVELOPE);
        }
        assertThat(column("envelope::text", id)).doesNotContain("onclick").doesNotContain("script");
    }

    @Test
    void 사진_위치에_다른_칸이나_너무_큰_수가_있으면_거절한다() {
        Long id = draft();
        for (String bad : new String[] {"{\"x\":1,\"y\":2,\"scale\":1,\"junk\":\"a\"}", "{\"x\":1e999,\"y\":2,\"scale\":1}",
                "{\"x\":1,\"y\":2,\"scale\":10000000}"}) {
            assertCode(() -> service.saveDraft(friend, id, new LetterService.Patch(null, json.readTree(bad), null, null, null, null)),
                    LetterErrorCode.INVALID_PHOTO_LAYOUT);
        }
    }

    @Test
    void 같은_편지에_동시에_저장해도_서로의_칸을_덮어쓰지_않는다() throws Exception {
        java.util.Map<String, String> vault = new java.util.concurrent.ConcurrentHashMap<>();
        java.util.concurrent.atomic.AtomicInteger seq = new java.util.concurrent.atomic.AtomicInteger();
        when(cipher.encrypt(anyString())).thenAnswer(inv -> {
            String id = "C" + seq.incrementAndGet();
            vault.put(id, inv.getArgument(0));
            return "{\"v\":1,\"kid\":\"k\",\"edk\":\"e\",\"iv\":\"i\",\"ct\":\"" + id + "\"}";
        });
        when(cipher.decrypt(anyString())).thenAnswer(inv -> vault.get(json.readTree((String) inv.getArgument(0)).get("ct").asString()));
        Long id = draft();
        service.saveDraft(friend, id, patch("처음", null, null, null));
        JsonNode layout = json.readTree("{\"x\":1,\"y\":2,\"scale\":1}");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 15; i++) {
                int round = i;
                CountDownLatch go = new CountDownLatch(1);
                Future<?> a = pool.submit(() -> { go.await(); service.saveDraft(friend, id, patch("본문" + round, null, null, null)); return null; });
                Future<?> b = pool.submit(() -> { go.await(); service.saveDraft(friend, id, new LetterService.Patch(null, layout, null, null, null, null)); return null; });
                go.countDown();
                a.get();
                b.get();
                JsonNode data = json.readTree(vault.get(json.readTree(column("letter_data::text", id)).get("ct").asString()));
                assertThat(data.get("content").asString()).isEqualTo("본문" + round);
                assertThat(data.has("photoLayout")).as("round " + round).isTrue();
                jdbc.update("UPDATE letters SET letter_data = NULL WHERE letter_id = ?", id);
                service.saveDraft(friend, id, patch("초기", null, null, null));
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private void assertCode(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }

    /** 다른 세션이 advisory lock을 기다리는 중인지 DB에서 확인한다(시간 대기 대신 실제 경합을 본다). */
    private void awaitAdvisoryLockWaiter() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            Long waiting = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity "
                    + "WHERE wait_event_type = 'Lock' AND wait_event = 'advisory'", Long.class);
            if (waiting > 0) return;
            Thread.sleep(50);
        }
        throw new AssertionError("5초 안에 advisory lock을 기다리는 세션이 없다");
    }
}
