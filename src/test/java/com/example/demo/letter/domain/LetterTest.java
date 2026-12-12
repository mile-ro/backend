package com.example.demo.letter.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.exception.ErrorCode;
import com.example.demo.letter.exception.LetterErrorCode;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.user.domain.User;
import java.time.Instant;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class LetterTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T00:00:00Z"); // 편지를 만든 시각
    private static final Instant SEALED_AT = Instant.parse("2026-12-02T00:00:00Z"); // 봉인한 시각 (만든 지 하루 뒤)
    private static final String VALID_HASH = "a".repeat(64); // SHA-256 hex
    private static final User SENDER = User.create("a@b.com", null, CREATED_AT);

    private static Letter draft() {
        return Letter.create(SENDER, "민수", "잘 지내?", "{\"body\":\"enc\"}", "11110", CREATED_AT);
    }

    @Nested
    class create {

        @Test
        void 정상_생성하면_DRAFT이고_봉인_관련_필드는_null이다() {
            Letter letter = draft();

            assertThat(letter.getSender()).isSameAs(SENDER);
            assertThat(letter.getSenderNickname()).isEqualTo("민수");
            assertThat(letter.getHanmadi()).isEqualTo("잘 지내?");
            assertThat(letter.getLetterData()).isEqualTo("{\"body\":\"enc\"}");
            assertThat(letter.getDepartureSigunguCode()).isEqualTo("11110");
            assertThat(letter.getStatus()).isEqualTo(LetterStatus.DRAFT);
            assertThat(letter.getShareTokenHash()).isNull();
            assertThat(letter.getSealedAt()).isNull();
            assertThat(letter.getFirstOpenedAt()).isNull();
            assertThat(letter.getCreatedAt()).isEqualTo(CREATED_AT);
            assertThat(letter.getUpdatedAt()).isEqualTo(CREATED_AT);
        }

        @Test
        void 본문과_출발지는_null이어도_생성된다() {
            Letter letter = Letter.create(SENDER, "민수", "잘 지내?", null, null, CREATED_AT);

            assertThat(letter.getLetterData()).isNull();
            assertThat(letter.getDepartureSigunguCode()).isNull();
        }

        @Test
        void 닉네임과_한마디가_경계_길이면_생성된다() {
            Letter letter = Letter.create(SENDER, "가".repeat(10), "나".repeat(100), null, null, CREATED_AT);

            assertThat(letter.getSenderNickname()).hasSize(10);
            assertThat(letter.getHanmadi()).hasSize(100);
        }

        @Test
        void 보낸_사람이_null이면_SENDER_REQUIRED() {
            assertCode(() -> Letter.create(null, "민수", "안녕", null, null, CREATED_AT),
                    LetterErrorCode.SENDER_REQUIRED);
        }

        @Test
        void 닉네임이_null_또는_blank면_NICKNAME_REQUIRED() {
            assertCode(() -> Letter.create(SENDER, null, "안녕", null, null, CREATED_AT),
                    LetterErrorCode.NICKNAME_REQUIRED);
            assertCode(() -> Letter.create(SENDER, "  ", "안녕", null, null, CREATED_AT),
                    LetterErrorCode.NICKNAME_REQUIRED);
        }

        @Test
        void 닉네임이_10자를_넘으면_NICKNAME_TOO_LONG() {
            assertCode(() -> Letter.create(SENDER, "가".repeat(11), "안녕", null, null, CREATED_AT),
                    LetterErrorCode.NICKNAME_TOO_LONG);
        }

        @Test
        void 한마디가_null_또는_blank면_HANMADI_REQUIRED() {
            assertCode(() -> Letter.create(SENDER, "민수", null, null, null, CREATED_AT),
                    LetterErrorCode.HANMADI_REQUIRED);
            assertCode(() -> Letter.create(SENDER, "민수", " ", null, null, CREATED_AT),
                    LetterErrorCode.HANMADI_REQUIRED);
        }

        @Test
        void 한마디가_100자를_넘으면_HANMADI_TOO_LONG() {
            assertCode(() -> Letter.create(SENDER, "민수", "나".repeat(101), null, null, CREATED_AT),
                    LetterErrorCode.HANMADI_TOO_LONG);
        }

        @Test
        void 시군구코드가_5자리_숫자가_아니면_INVALID_SIGUNGU_CODE() {
            assertCode(() -> Letter.create(SENDER, "민수", "안녕", null, "1111", CREATED_AT),
                    LetterErrorCode.INVALID_SIGUNGU_CODE);
            assertCode(() -> Letter.create(SENDER, "민수", "안녕", null, "111100", CREATED_AT),
                    LetterErrorCode.INVALID_SIGUNGU_CODE);
            assertCode(() -> Letter.create(SENDER, "민수", "안녕", null, "1111a", CREATED_AT),
                    LetterErrorCode.INVALID_SIGUNGU_CODE);
        }

        @Test
        void now가_null이면_CREATED_AT_REQUIRED() {
            assertCode(() -> Letter.create(SENDER, "민수", "안녕", null, null, null),
                    LetterErrorCode.CREATED_AT_REQUIRED);
        }
    }

    @Nested
    class sealMailbox {

        @Test
        void 토큰_없이_봉인되고_빈_칸이면_MISSING_FIELDS() {
            Letter l = Letter.createMailbox(SENDER, "커비", com.example.demo.milemap.domain.MileMap.create(
                    SENDER, com.example.demo.milemap.domain.MileMapKind.PERSONAL, "혜지", "11440", VALID_HASH,
                    Instant.parse("2026-12-24T15:00:00Z"), CREATED_AT), null, "{\"v\":1}", SEALED_AT);
            assertCode(() -> l.sealMailbox(SEALED_AT), LetterErrorCode.MISSING_FIELDS);
            l.saveDraft(null, null, "11110", SEALED_AT);

            l.sealMailbox(SEALED_AT);

            assertThat(l.getStatus()).isEqualTo(LetterStatus.SEALED);
            assertThat(l.getShareTokenHash()).isNull();
            assertCode(() -> l.sealMailbox(SEALED_AT), LetterErrorCode.ALREADY_SEALED);
        }
    }

    @Nested
    class seal {

        @Test
        void 봉인하면_SEALED가_되고_토큰해시와_시각이_세팅된다() {
            Letter letter = draft();

            letter.sealDistance(VALID_HASH, SEALED_AT);

            assertThat(letter.getStatus()).isEqualTo(LetterStatus.SEALED);
            assertThat(letter.getShareTokenHash()).isEqualTo(VALID_HASH);
            assertThat(letter.getSealedAt()).isEqualTo(SEALED_AT);
            assertThat(letter.getUpdatedAt()).isEqualTo(SEALED_AT);
            assertThat(letter.getCreatedAt()).isEqualTo(CREATED_AT);
        }

        @Test
        void 이미_봉인된_편지를_다시_봉인하면_ALREADY_SEALED() {
            Letter letter = draft();
            letter.sealDistance(VALID_HASH, SEALED_AT);

            assertCode(() -> letter.sealDistance("b".repeat(64), SEALED_AT), LetterErrorCode.ALREADY_SEALED);
            assertThat(letter.getShareTokenHash()).isEqualTo(VALID_HASH); // 기존 값 유지
        }

        @Test
        void 토큰해시가_null_또는_blank면_SHARE_TOKEN_HASH_REQUIRED() {
            assertCode(() -> draft().sealDistance(null, SEALED_AT), LetterErrorCode.SHARE_TOKEN_HASH_REQUIRED);
            assertCode(() -> draft().sealDistance(" ", SEALED_AT), LetterErrorCode.SHARE_TOKEN_HASH_REQUIRED);
        }

        @Test
        void 토큰해시가_64자리_hex가_아니면_INVALID_SHARE_TOKEN_HASH() {
            assertCode(() -> draft().sealDistance("short", SEALED_AT), LetterErrorCode.INVALID_SHARE_TOKEN_HASH);
            assertCode(() -> draft().sealDistance("g".repeat(64), SEALED_AT), LetterErrorCode.INVALID_SHARE_TOKEN_HASH);
        }

        @Test
        void 실패한_봉인은_DRAFT_상태를_유지한다() {
            Letter letter = draft();

            assertCode(() -> letter.sealDistance("short", SEALED_AT), LetterErrorCode.INVALID_SHARE_TOKEN_HASH);

            assertThat(letter.getStatus()).isEqualTo(LetterStatus.DRAFT);
            assertThat(letter.getSealedAt()).isNull();
        }

        @Test
        void now가_null이면_SEALED_AT_REQUIRED() {
            assertCode(() -> draft().sealDistance(VALID_HASH, null), LetterErrorCode.SEALED_AT_REQUIRED);
        }
    }

    @Nested
    class createMailbox {

        private final com.example.demo.milemap.domain.MileMap map = com.example.demo.milemap.domain.MileMap.create(
                SENDER, com.example.demo.milemap.domain.MileMapKind.PERSONAL, "혜지", "11440", VALID_HASH,
                Instant.parse("2026-12-24T15:00:00Z"), CREATED_AT);

        @Test
        void 마일맵_편지는_MAILBOX이고_한마디가_없다() {
            Letter letter = Letter.createMailbox(SENDER, "산타 1", map, "{\"design\":\"SOCK\"}", null, CREATED_AT);

            assertThat(letter.getType()).isEqualTo(LetterType.MAILBOX);
            assertThat(letter.getMileMap()).isSameAs(map);
            assertThat(letter.getHanmadi()).isNull();
            assertThat(letter.getEnvelope()).isEqualTo("{\"design\":\"SOCK\"}");
            assertThat(letter.getStatus()).isEqualTo(LetterStatus.DRAFT);
            assertThat(letter.getHiddenAt()).isNull();
        }

        @Test
        void 닉네임은_10자까지_허용하고_11자는_거절한다() {
            assertThat(Letter.createMailbox(SENDER, "가".repeat(10), map, null, null, CREATED_AT).getSenderNickname())
                    .hasSize(10);
            assertCode(() -> Letter.createMailbox(SENDER, "가".repeat(11), map, null, null, CREATED_AT),
                    LetterErrorCode.NICKNAME_TOO_LONG);
        }

        @Test
        void 거리_편지는_DISTANCE이고_마일맵이_없다() {
            assertThat(draft().getType()).isEqualTo(LetterType.DISTANCE);
            assertThat(draft().getMileMap()).isNull();
        }

        @Test
        void 마일맵이_null이면_MILEMAP_REQUIRED() {
            assertCode(() -> Letter.createMailbox(SENDER, "산타 1", null, null, null, CREATED_AT),
                    LetterErrorCode.MILEMAP_REQUIRED);
        }
    }

    @Nested
    class changeNickname {

        private final com.example.demo.milemap.domain.MileMap map = com.example.demo.milemap.domain.MileMap.create(
                SENDER, com.example.demo.milemap.domain.MileMapKind.PERSONAL, "혜지", "11440", VALID_HASH,
                Instant.parse("2026-12-24T15:00:00Z"), CREATED_AT);

        private Letter mailbox() {
            return Letter.createMailbox(SENDER, "산타 1", map, null, null, CREATED_AT);
        }

        @Test
        void 초안이면_닉네임과_수정_시각이_바뀐다() {
            Letter letter = mailbox();

            letter.changeNickname("산타 7", SEALED_AT);

            assertThat(letter.getSenderNickname()).isEqualTo("산타 7");
            assertThat(letter.getUpdatedAt()).isEqualTo(SEALED_AT);
        }

        @Test
        void 봉인된_뒤에는_ALREADY_SEALED() {
            Letter letter = mailbox();
            letter.sealDistance(VALID_HASH, SEALED_AT);

            assertCode(() -> letter.changeNickname("산타 7", SEALED_AT), LetterErrorCode.ALREADY_SEALED);
        }

        @Test
        void 닉네임은_10자까지_바꿀_수_있다() {
            Letter letter = mailbox();

            letter.changeNickname("가".repeat(10), SEALED_AT);

            assertThat(letter.getSenderNickname()).hasSize(10);
        }

        @Test
        void 빈_닉네임과_11자_닉네임과_제어문자는_거절한다() {
            assertCode(() -> mailbox().changeNickname(" ", SEALED_AT), LetterErrorCode.NICKNAME_REQUIRED);
            assertCode(() -> mailbox().changeNickname("가".repeat(11), SEALED_AT), LetterErrorCode.NICKNAME_TOO_LONG);
            assertCode(() -> mailbox().changeNickname("산타\u0000", SEALED_AT), LetterErrorCode.INVALID_NICKNAME);
            assertCode(() -> mailbox().changeNickname("산타\n루돌프", SEALED_AT), LetterErrorCode.INVALID_NICKNAME);
        }
    }

    @Nested
    class saveDraft {

        @Test
        void 값이_있는_칸만_바뀌고_null인_칸은_그대로다() {
            Letter letter = Letter.create(SENDER, "민수", "안녕", "{\"a\":1}", "11110", CREATED_AT);

            letter.saveDraft("{\"design\":1}", null, null, SEALED_AT);

            assertThat(letter.getEnvelope()).isEqualTo("{\"design\":1}");
            assertThat(letter.getLetterData()).isEqualTo("{\"a\":1}");
            assertThat(letter.getDepartureSigunguCode()).isEqualTo("11110");
            assertThat(letter.getUpdatedAt()).isEqualTo(SEALED_AT);
        }

        @Test
        void 잘못된_시군구_코드는_거절하고_올바른_코드는_받는다() {
            assertCode(() -> draft().saveDraft(null, null, "1111", SEALED_AT), LetterErrorCode.INVALID_SIGUNGU_CODE);

            Letter letter = draft();
            letter.saveDraft(null, null, "26110", SEALED_AT);
            assertThat(letter.getDepartureSigunguCode()).isEqualTo("26110");
        }

        @Test
        void 시각이_null이면_CREATED_AT_REQUIRED() {
            assertCode(() -> draft().saveDraft(null, null, null, null), LetterErrorCode.CREATED_AT_REQUIRED);
        }
    }

    @Nested
    class changeLetterData {

        @Test
        void 초안이면_본문과_수정_시각이_바뀐다() {
            Letter letter = draft();

            letter.changeLetterData("{\"v\":2}", SEALED_AT);

            assertThat(letter.getLetterData()).isEqualTo("{\"v\":2}");
            assertThat(letter.getUpdatedAt()).isEqualTo(SEALED_AT);
        }

        @Test
        void 봉인된_뒤에는_ALREADY_SEALED() {
            Letter letter = draft();
            letter.sealDistance(VALID_HASH, SEALED_AT);

            assertCode(() -> letter.changeLetterData("{}", SEALED_AT), LetterErrorCode.ALREADY_SEALED);
        }

        @Test
        void 시각이_null이면_CREATED_AT_REQUIRED() {
            assertCode(() -> draft().changeLetterData("{}", null), LetterErrorCode.CREATED_AT_REQUIRED);
        }
    }

    @Nested
    class markFirstOpened {

        @Test
        void 처음_열린_시각만_남기고_다시_열어도_바뀌지_않는다() {
            Letter letter = draft();

            letter.markFirstOpened(SEALED_AT);
            letter.markFirstOpened(SEALED_AT.plusSeconds(60));

            assertThat(letter.getFirstOpenedAt()).isEqualTo(SEALED_AT);
        }
    }

    private void assertCode(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(LetterException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
