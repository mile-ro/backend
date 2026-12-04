package com.example.demo.milemap.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.exception.ErrorCode;
import com.example.demo.milemap.exception.MileMapErrorCode;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.user.domain.User;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class MileMapTest {

    private static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z"); // 12/25 0시 KST
    private static final String HASH = "a".repeat(64);
    private static final User OWNER = User.create(null, null, NOW);

    private static MileMap map() {
        return MileMap.create(OWNER, MileMapKind.PERSONAL, "혜지", "11440", HASH, OPENS_AT, NOW);
    }

    @Test
    void 정상_생성하면_값이_들어가고_공개_ID가_생긴다() {
        MileMap m = map();

        assertThat(m.getPublicId()).isNotNull();
        assertThat(m.getOwner()).isSameAs(OWNER);
        assertThat(m.getKind()).isEqualTo(MileMapKind.PERSONAL);
        assertThat(m.getName()).isEqualTo("혜지");
        assertThat(m.getHomeSigunguCode()).isEqualTo("11440");
        assertThat(m.getManageTokenHash()).isEqualTo(HASH);
        assertThat(m.getOpensAt()).isEqualTo(OPENS_AT);
        assertThat(m.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void 이름이_20자면_생성되고_21자면_NAME_TOO_LONG() {
        assertThat(MileMap.create(OWNER, MileMapKind.PLACE, "가".repeat(20), "11440", HASH, OPENS_AT, NOW)
                .getName()).hasSize(20);
        assertCode(() -> MileMap.create(OWNER, MileMapKind.PERSONAL, "가".repeat(21), "11440", HASH, OPENS_AT, NOW),
                MileMapErrorCode.NAME_TOO_LONG);
    }

    @Test
    void 필수값이_없으면_각각_에러코드() {
        assertCode(() -> MileMap.create(null, MileMapKind.PERSONAL, "a", "11440", HASH, OPENS_AT, NOW), MileMapErrorCode.OWNER_REQUIRED);
        assertCode(() -> MileMap.create(OWNER, null, "a", "11440", HASH, OPENS_AT, NOW), MileMapErrorCode.KIND_REQUIRED);
        assertCode(() -> MileMap.create(OWNER, MileMapKind.PERSONAL, " ", "11440", HASH, OPENS_AT, NOW), MileMapErrorCode.NAME_REQUIRED);
        assertCode(() -> MileMap.create(OWNER, MileMapKind.PERSONAL, "a", "11440", HASH, null, NOW), MileMapErrorCode.OPENS_AT_REQUIRED);
        assertCode(() -> MileMap.create(OWNER, MileMapKind.PERSONAL, "a", "11440", HASH, OPENS_AT, null), MileMapErrorCode.CREATED_AT_REQUIRED);
    }

    @Test
    void 시군구코드와_토큰해시_형식이_틀리면_거절() {
        assertCode(() -> MileMap.create(OWNER, MileMapKind.PERSONAL, "a", "1144", HASH, OPENS_AT, NOW), MileMapErrorCode.INVALID_SIGUNGU_CODE);
        assertCode(() -> MileMap.create(OWNER, MileMapKind.PERSONAL, "a", null, HASH, OPENS_AT, NOW), MileMapErrorCode.INVALID_SIGUNGU_CODE);
        assertCode(() -> MileMap.create(OWNER, MileMapKind.PERSONAL, "a", "11440", "short", OPENS_AT, NOW), MileMapErrorCode.INVALID_MANAGE_TOKEN_HASH);
    }

    @Test
    void 관리_토큰_해시를_바꿀_수_있고_형식이_틀리면_거절() {
        MileMap m = map();
        String next = "b".repeat(64);

        m.changeManageTokenHash(next);

        assertThat(m.getManageTokenHash()).isEqualTo(next);
        assertCode(() -> m.changeManageTokenHash("short"), MileMapErrorCode.INVALID_MANAGE_TOKEN_HASH);
        assertCode(() -> m.changeManageTokenHash(null), MileMapErrorCode.INVALID_MANAGE_TOKEN_HASH);
        assertThat(m.getManageTokenHash()).isEqualTo(next);
    }

    private void assertCode(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(MileMapException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
