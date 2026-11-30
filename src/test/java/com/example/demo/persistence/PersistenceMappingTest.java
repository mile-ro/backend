package com.example.demo.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.archive.domain.Archive;
import com.example.demo.delivery.domain.Delivery;
import com.example.demo.delivery.exception.DeliveryErrorCode;
import com.example.demo.delivery.exception.DeliveryException;
import com.example.demo.emailverification.domain.EmailVerification;
import com.example.demo.global.exception.BusinessException;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

/**
 * 엔티티 매핑이 실제 DB(Postgres 컨테이너)에서 저장·조회되는지, DB 제약이 걸리는지 확인한다.
 * 스키마는 Flyway(db/migration)가 만들고, ddl-auto=validate가 엔티티와 일치하는지 검사한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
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
        void 저장된_사용자는_인스턴스가_달라도_ID가_같으면_자기_배송을_막는다() {
            User sender = savedUser("s@b.com");
            Letter letter = savedSealed(sender, HASH_A);
            em.clear(); // 위의 sender는 이제 분리된 상태
            User sameUser = em.find(User.class, sender.getId()); // 같은 ID, 다른 인스턴스

            assertThat(sameUser).isNotSameAs(sender);
            assertSelfDelivery(() -> Delivery.create(letter, sameUser, "26110", ARRIVED_AT, SEALED_AT));
        }

        @Test
        void 지연_로딩된_프록시_발신자도_ID로_자기_배송을_막는다() {
            User sender = savedUser("s@b.com");
            Long letterId = savedSealed(sender, HASH_A).getId();
            em.clear();
            Letter loaded = em.find(Letter.class, letterId); // sender는 프록시
            User sameUser = em.find(User.class, sender.getId());

            assertSelfDelivery(() -> Delivery.create(loaded, sameUser, "26110", ARRIVED_AT, SEALED_AT));
        }

        @Test
        void 지연_로딩된_편지라도_다른_사용자에게는_배송을_만들_수_있다() {
            Long letterId = savedSealed(savedUser("s@b.com"), HASH_A).getId();
            User recipient = savedUser("r@b.com");
            em.clear();
            Letter loaded = em.find(Letter.class, letterId);
            User loadedRecipient = em.find(User.class, recipient.getId());

            assertThatCode(() -> Delivery.create(loaded, loadedRecipient, "26110", ARRIVED_AT, SEALED_AT))
                    .doesNotThrowAnyException();
        }

        private void assertSelfDelivery(Runnable action) {
            assertThatThrownBy(action::run)
                    .isInstanceOf(DeliveryException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(DeliveryErrorCode.SELF_DELIVERY_NOT_ALLOWED);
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

    /** 생성된 DDL의 NOT NULL 여부가 ERD와 같은지 DB 메타데이터로 직접 확인한다. */
    @Nested
    class columns {

        private static final List<String> NOT_NULL = List.of(
                "users.user_id", "users.created_at",
                "letters.letter_id", "letters.sender_id", "letters.sender_nickname", "letters.hanmadi",
                "letters.status", "letters.created_at", "letters.updated_at",
                "deliveries.delivery_id", "deliveries.letter_id", "deliveries.recipient_user_id",
                "deliveries.arrived_at", "deliveries.created_at",
                "archives.archive_id", "archives.user_id", "archives.letter_id", "archives.archived_at",
                "sessions.session_id", "sessions.user_id", "sessions.token_hash",
                "sessions.expires_at", "sessions.created_at",
                "email_verifications.verification_id", "email_verifications.user_id",
                "email_verifications.email", "email_verifications.token_hash", "email_verifications.purpose",
                "email_verifications.letter_id", "email_verifications.expires_at", "email_verifications.created_at",
                "letter_events.event_id", "letter_events.event", "letter_events.user_id",
                "letter_events.created_at");

        private static final List<String> NULLABLE = List.of(
                "users.email", "users.kakao_id", "users.verified_at",
                "letters.letter_data", "letters.departure_sigungu_code", "letters.share_token_hash",
                "letters.sealed_at", "letters.first_opened_at",
                "deliveries.arrival_sigungu_code",
                "sessions.revoked_at",
                "email_verifications.used_at",
                "letter_events.letter_id", "letter_events.source", "letter_events.props");

        @Test
        void NOT_NULL_컬럼과_NULL_허용_컬럼이_ERD_의도대로_생성된다() {
            Map<String, String> isNullable = new HashMap<>();
            List<?> rows = em.getEntityManager().createNativeQuery(
                    "select lower(table_name), lower(column_name), is_nullable "
                            + "from information_schema.columns where table_schema = 'public'").getResultList();
            for (Object row : rows) {
                Object[] c = (Object[]) row;
                isNullable.put(c[0] + "." + c[1], (String) c[2]);
            }

            assertThat(NOT_NULL).allSatisfy(col -> assertThat(isNullable.get(col)).as(col).isEqualTo("NO"));
            assertThat(NULLABLE).allSatisfy(col -> assertThat(isNullable.get(col)).as(col).isEqualTo("YES"));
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
