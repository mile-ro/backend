package com.example.demo.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.archive.domain.Archive;
import com.example.demo.delivery.domain.Delivery;
import com.example.demo.emailverification.domain.EmailVerification;
import com.example.demo.emailverification.domain.VerificationPurpose;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letterevent.domain.LetterEvent;
import com.example.demo.letterevent.domain.LetterEventType;
import com.example.demo.session.domain.Session;
import com.example.demo.user.domain.User;
import jakarta.persistence.PersistenceException;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

/** 엔티티 매핑이 실제 DB(H2)에서 저장·조회되는지, DB 제약이 걸리는지 확인한다. */
@DataJpaTest
class PersistenceMappingTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant SEALED_AT = Instant.parse("2026-12-02T00:00:00Z");
    private static final Instant ARRIVED_AT = Instant.parse("2026-12-04T00:00:00Z");
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);

    @Autowired
    TestEntityManager em;

    // ---- 헬퍼: 저장 후 영속성 컨텍스트를 비워서, 이후 find가 실제 DB 조회가 되게 한다 ----

    private User savedUser(String email) {
        return em.persistAndFlush(User.create(email, null, CREATED_AT));
    }

    private Letter savedDraft(User sender) {
        return em.persistAndFlush(Letter.create(sender, "민수", "잘 지내?", "{\"body\":\"enc\"}", "11110", CREATED_AT));
    }

    private Letter savedSealed(User sender, String hash) {
        Letter letter = Letter.create(sender, "민수", "잘 지내?", null, "11110", CREATED_AT);
        letter.seal(hash, SEALED_AT);
        return em.persistAndFlush(letter);
    }

    private void assertDbRejects(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(PersistenceException.class);
    }

    @Nested
    class user {

        @Test
        void 저장_후_조회하면_값이_그대로다() {
            Long id = savedUser("a@b.com").getId();
            em.clear();

            User found = em.find(User.class, id);

            assertThat(found.getEmail()).isEqualTo("a@b.com");
            assertThat(found.getCreatedAt()).isEqualTo(CREATED_AT);
        }

        @Test
        void 같은_이메일은_저장할_수_없다() {
            savedUser("a@b.com");

            assertDbRejects(() -> savedUser("a@b.com"));
        }

        @Test
        void 같은_카카오ID는_저장할_수_없다() {
            em.persistAndFlush(User.create(null, 1L, CREATED_AT));

            assertDbRejects(() -> em.persistAndFlush(User.create(null, 1L, CREATED_AT)));
        }

        @Test
        void 익명_사용자는_여러_명_저장된다() {
            assertThatCode(() -> {
                em.persistAndFlush(User.create(null, null, CREATED_AT));
                em.persistAndFlush(User.create(null, null, CREATED_AT));
            }).doesNotThrowAnyException();
        }
    }

    @Nested
    class letter {

        @Test
        void 저장_후_조회하면_JSON_본문_시군구코드_상태가_그대로다() {
            Long id = savedDraft(savedUser("a@b.com")).getId();
            em.clear();

            Letter found = em.find(Letter.class, id);

            assertThat(found.getLetterData()).contains("body", "enc");
            assertThat(found.getDepartureSigunguCode()).isEqualTo("11110");
            assertThat(found.getStatus()).isEqualTo(LetterStatus.DRAFT);
            assertThat(found.getSender().getEmail()).isEqualTo("a@b.com");
        }

        @Test
        void 봉인한_편지는_해시와_상태가_저장된다() {
            Long id = savedSealed(savedUser("a@b.com"), HASH_A).getId();
            em.clear();

            Letter found = em.find(Letter.class, id);

            assertThat(found.getStatus()).isEqualTo(LetterStatus.SEALED);
            assertThat(found.getShareTokenHash()).isEqualTo(HASH_A);
            assertThat(found.getSealedAt()).isEqualTo(SEALED_AT);
        }

        @Test
        void 같은_공유_토큰_해시는_저장할_수_없다() {
            User sender = savedUser("a@b.com");
            savedSealed(sender, HASH_A);

            assertDbRejects(() -> savedSealed(sender, HASH_A));
        }

        @Test
        void 봉인_전_편지는_해시가_null이라_여러_개_저장된다() {
            User sender = savedUser("a@b.com");

            assertThatCode(() -> {
                savedDraft(sender);
                savedDraft(sender);
            }).doesNotThrowAnyException();
        }
    }

    @Nested
    class delivery {

        @Test
        void 저장_후_조회하면_값이_그대로다() {
            Letter letter = savedSealed(savedUser("s@b.com"), HASH_A);
            User recipient = savedUser("r@b.com");
            Long id = em.persistAndFlush(Delivery.create(letter, recipient, "26110", ARRIVED_AT, SEALED_AT)).getId();
            em.clear();

            Delivery found = em.find(Delivery.class, id);

            assertThat(found.getArrivalSigunguCode()).isEqualTo("26110");
            assertThat(found.getArrivedAt()).isEqualTo(ARRIVED_AT);
            assertThat(found.getRecipient().getEmail()).isEqualTo("r@b.com");
        }

        @Test
        void 한_편지에_배송은_하나만_저장된다() {
            Letter letter = savedSealed(savedUser("s@b.com"), HASH_A);
            em.persistAndFlush(Delivery.create(letter, savedUser("r1@b.com"), "26110", ARRIVED_AT, SEALED_AT));

            assertDbRejects(() -> em.persistAndFlush(
                    Delivery.create(letter, savedUser("r2@b.com"), "26110", ARRIVED_AT, SEALED_AT)));
        }
    }

    @Nested
    class archive {

        @Test
        void 같은_사용자가_같은_편지를_두_번_보관할_수_없다() {
            User owner = savedUser("o@b.com");
            Letter letter = savedSealed(savedUser("s@b.com"), HASH_A);
            em.persistAndFlush(Archive.create(owner, letter, CREATED_AT));

            assertDbRejects(() -> em.persistAndFlush(Archive.create(owner, letter, CREATED_AT)));
        }

        @Test
        void 다른_사용자는_같은_편지를_보관할_수_있다() {
            Letter letter = savedSealed(savedUser("s@b.com"), HASH_A);
            em.persistAndFlush(Archive.create(savedUser("o1@b.com"), letter, CREATED_AT));

            assertThatCode(() -> em.persistAndFlush(Archive.create(savedUser("o2@b.com"), letter, CREATED_AT)))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    class session {

        @Test
        void 저장_후_조회하면_값이_그대로다() {
            User user = savedUser("a@b.com");
            Instant expiresAt = CREATED_AT.plus(Duration.ofDays(14));
            Long id = em.persistAndFlush(Session.create(user, HASH_A, expiresAt, CREATED_AT)).getId();
            em.clear();

            Session found = em.find(Session.class, id);

            assertThat(found.getTokenHash()).isEqualTo(HASH_A);
            assertThat(found.getExpiresAt()).isEqualTo(expiresAt);
            assertThat(found.getRevokedAt()).isNull();
        }

        @Test
        void 같은_토큰_해시는_저장할_수_없다() {
            User user = savedUser("a@b.com");
            Instant expiresAt = CREATED_AT.plus(Duration.ofDays(14));
            em.persistAndFlush(Session.create(user, HASH_A, expiresAt, CREATED_AT));

            assertDbRejects(() -> em.persistAndFlush(Session.create(user, HASH_A, expiresAt, CREATED_AT)));
        }
    }

    @Nested
    class emailVerification {

        @Test
        void 저장_후_조회하면_목적과_편지가_그대로다() {
            User user = savedUser("a@b.com");
            Letter letter = savedDraft(user);
            Instant expiresAt = CREATED_AT.plus(Duration.ofMinutes(15));
            Long id = em.persistAndFlush(EmailVerification.create(
                    user, "a@b.com", HASH_A, VerificationPurpose.SEAL, letter, expiresAt, CREATED_AT)).getId();
            em.clear();

            EmailVerification found = em.find(EmailVerification.class, id);

            assertThat(found.getPurpose()).isEqualTo(VerificationPurpose.SEAL);
            assertThat(found.getLetter().getId()).isEqualTo(letter.getId());
            assertThat(found.getUsedAt()).isNull();
        }

        @Test
        void 같은_토큰_해시는_저장할_수_없다() {
            User user = savedUser("a@b.com");
            Letter letter = savedDraft(user);
            Instant expiresAt = CREATED_AT.plus(Duration.ofMinutes(15));
            em.persistAndFlush(EmailVerification.create(
                    user, "a@b.com", HASH_A, VerificationPurpose.SEAL, letter, expiresAt, CREATED_AT));

            assertDbRejects(() -> em.persistAndFlush(EmailVerification.create(
                    user, "a@b.com", HASH_A, VerificationPurpose.DRAFT, letter, expiresAt, CREATED_AT)));
        }
    }

    @Nested
    class letterEvent {

        @Test
        void 편지_없는_이벤트도_저장되고_JSON_props가_보존된다() {
            User user = savedUser("a@b.com");
            Long id = em.persistAndFlush(LetterEvent.create(
                    user, null, LetterEventType.SHARE, "kakao", "{\"channel\":\"kakao\"}", CREATED_AT)).getId();
            em.clear();

            LetterEvent found = em.find(LetterEvent.class, id);

            assertThat(found.getEvent()).isEqualTo(LetterEventType.SHARE);
            assertThat(found.getLetter()).isNull();
            assertThat(found.getSource()).isEqualTo("kakao");
            assertThat(found.getProps()).contains("channel", "kakao");
        }
    }
}
