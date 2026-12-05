package com.example.demo.milemap.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class MileMapErrorCodeTest {

    @Test
    void API_계약에_있는_에러만_400이_아니다() {
        assertThat(MileMapErrorCode.INVALID_MANAGE_TOKEN.status()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(MileMapErrorCode.MAILBOX_NOT_FOUND.status()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(MileMapErrorCode.NOT_MAILBOX_OWNER.status()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(MileMapErrorCode.SEASON_CLOSED.status()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(MileMapErrorCode.MAILBOX_ALREADY_EXISTS.status()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void 도메인_검증_에러는_모두_400이다() {
        Set<MileMapErrorCode> api = EnumSet.of(MileMapErrorCode.INVALID_MANAGE_TOKEN,
                MileMapErrorCode.MAILBOX_NOT_FOUND, MileMapErrorCode.NOT_MAILBOX_OWNER,
                MileMapErrorCode.SEASON_CLOSED, MileMapErrorCode.MAILBOX_ALREADY_EXISTS);
        EnumSet.complementOf(EnumSet.copyOf(api))
                .forEach(code -> assertThat(code.status()).as(code.name()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
