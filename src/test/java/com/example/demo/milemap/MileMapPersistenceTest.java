package com.example.demo.milemap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterType;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.user.domain.User;
import jakarta.persistence.PersistenceException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** V2 마이그레이션이 만든 표와 제약이 실제 Postgres에서 동작하는지 확인한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MileMapPersistenceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z");

    @Autowired
    TestEntityManager em;
    @Autowired
    JdbcTemplate jdbc;

    private User user() {
        return em.persistAndFlush(User.create(null, null, NOW));
    }

    private MileMap map(User owner, MileMapKind kind, String hash) {
        return em.persistAndFlush(MileMap.create(owner, kind, "혜지", "11440", hash, OPENS_AT, NOW));
    }

    private void assertDbRejects(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(PersistenceException.class);
    }

    @Test
    void 저장_후_조회하면_값이_그대로다() {
        MileMap saved = map(user(), MileMapKind.PERSONAL, "a".repeat(64));
        em.clear();

        MileMap found = em.find(MileMap.class, saved.getId());

        assertThat(found.getPublicId()).isEqualTo(saved.getPublicId());
        assertThat(found.getHomeSigunguCode()).isEqualTo("11440");
        assertThat(found.getOpensAt()).isEqualTo(OPENS_AT);
    }

    @Test
    void 한_사람이_개인_마일맵을_둘_만들_수_없다() {
        User owner = user();
        map(owner, MileMapKind.PERSONAL, "a".repeat(64));

        assertDbRejects(() -> map(owner, MileMapKind.PERSONAL, "b".repeat(64)));
    }

    @Test
    void 관리_토큰_해시는_겹칠_수_없다() {
        map(user(), MileMapKind.PERSONAL, "a".repeat(64));

        assertDbRejects(() -> map(user(), MileMapKind.PERSONAL, "a".repeat(64)));
    }

    @Test
    void 마일맵_편지를_저장하고_조회하면_종류와_봉투가_그대로다() {
        User owner = user();
        MileMap map = map(owner, MileMapKind.PERSONAL, "a".repeat(64));
        Letter saved = em.persistAndFlush(Letter.createMailbox(user(), "산타 1", map, "{\"design\":\"SOCK\"}", null, NOW));
        em.clear();

        Letter found = em.find(Letter.class, saved.getId());

        assertThat(found.getType()).isEqualTo(LetterType.MAILBOX);
        assertThat(found.getHanmadi()).isNull();
        assertThat(found.getEnvelope()).contains("SOCK");
    }

    @Test
    void 같은_마일맵에서_닉네임이_같아도_저장된다() {
        // V5에서 고유 인덱스를 없앴다: 풀(25개)을 다 쓰면 같은 이름이 다시 나올 수 있다
        MileMap map = map(user(), MileMapKind.PERSONAL, "a".repeat(64));
        em.persistAndFlush(Letter.createMailbox(user(), "커비", map, null, null, NOW));

        Letter second = em.persistAndFlush(Letter.createMailbox(user(), "커비", map, null, null, NOW));

        assertThat(second.getId()).isNotNull();
    }

    @Test
    void 같은_사람이_같은_마일맵에_초안을_둘_만들_수_없다() {
        MileMap map = map(user(), MileMapKind.PERSONAL, "a".repeat(64));
        User sender = user();
        em.persistAndFlush(Letter.createMailbox(sender, "커비", map, null, null, NOW));

        assertDbRejects(() -> em.persistAndFlush(Letter.createMailbox(sender, "소니", map, null, null, NOW)));
    }

    @Test
    void 봉인한_뒤에는_같은_사람이_같은_마일맵에_다시_초안을_쓸_수_있다() {
        MileMap map = map(user(), MileMapKind.PERSONAL, "a".repeat(64));
        User sender = user();
        Letter first = em.persistAndFlush(Letter.createMailbox(sender, "커비", map, null, null, NOW));
        first.sealDistance("a".repeat(64), NOW);
        em.flush();

        Letter second = em.persistAndFlush(Letter.createMailbox(sender, "소니", map, null, null, NOW));

        assertThat(second.getId()).isNotNull();
    }

    @Test
    void 다른_사람은_같은_마일맵에_각자_초안을_가질_수_있다() {
        MileMap map = map(user(), MileMapKind.PERSONAL, "a".repeat(64));
        em.persistAndFlush(Letter.createMailbox(user(), "커비", map, null, null, NOW));

        Letter other = em.persistAndFlush(Letter.createMailbox(user(), "소니", map, null, null, NOW));

        assertThat(other.getId()).isNotNull();
    }

    @Test
    void 마일맵_편지에_평문_본문을_넣으면_DB가_거절한다() {
        MileMap map = map(user(), MileMapKind.PERSONAL, "a".repeat(64));
        Long letterId = em.persistAndFlush(Letter.createMailbox(user(), "산타 1", map, null, null, NOW)).getId();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE letters SET letter_data = '{\"content\":\"평문\"}'::jsonb WHERE letter_id = ?", letterId))
                .hasMessageContaining("letters_mailbox_data_chk");
    }

    @Test
    void 마일맵_편지는_v만_있고_ct가_없으면_DB가_거절한다() {
        MileMap map = map(user(), MileMapKind.PERSONAL, "a".repeat(64));
        Long letterId = em.persistAndFlush(Letter.createMailbox(user(), "산타 1", map, null, null, NOW)).getId();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE letters SET letter_data = '{\"v\":1,\"kid\":\"k\"}'::jsonb WHERE letter_id = ?", letterId))
                .hasMessageContaining("letters_mailbox_data_chk");
    }

    @Test
    void 마일맵_편지는_암호화_모양이면_저장된다() {
        MileMap map = map(user(), MileMapKind.PERSONAL, "a".repeat(64));
        String encrypted = "{\"v\":1,\"kid\":\"k\",\"edk\":\"e\",\"iv\":\"i\",\"ct\":\"c\"}";

        Letter saved = em.persistAndFlush(Letter.createMailbox(user(), "산타 1", map, null, encrypted, NOW));

        assertThat(saved.getId()).isNotNull();
    }

    @Test
    void 거리_편지의_옛_평문_본문은_그대로_저장된다() {
        Letter saved = em.persistAndFlush(Letter.create(user(), "민수", "안녕", "{\"content\":\"옛 평문\"}", null, NOW));

        assertThat(saved.getId()).isNotNull();
    }

    @Test
    void 거리_편지가_마일맵을_가리키면_DB가_거절한다() {
        MileMap map = map(user(), MileMapKind.PERSONAL, "a".repeat(64));
        Long letterId = em.persistAndFlush(Letter.create(user(), "민수", "안녕", null, null, NOW)).getId();

        assertThatThrownBy(() -> jdbc.update("UPDATE letters SET map_id = ? WHERE letter_id = ?", map.getId(), letterId))
                .hasMessageContaining("letters_map_chk");
    }

    @Test
    void SEALED인데_봉인_시각이_없으면_DB가_거절한다() {
        Long letterId = em.persistAndFlush(Letter.create(user(), "민수", "안녕", null, null, NOW)).getId();

        assertThatThrownBy(() -> jdbc.update("UPDATE letters SET status = 'SEALED' WHERE letter_id = ?", letterId))
                .hasMessageContaining("letters_sealed_chk");
    }
}
