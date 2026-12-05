package com.example.demo.milemap.domain;

import static com.example.demo.milemap.domain.MileMapStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** 상태는 저장하지 않고 계산한다. 경계 시각(KST)과 편지 수별로 확인한다. */
class MileMapStatusTest {

    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z");   // KST 12/25 00:00
    private static final Instant CLOSES_AT = Instant.parse("2026-12-31T15:00:00Z");  // KST 1/1 00:00

    @Test
    void 시즌_종료는_오픈한_해의_다음_해_1월_1일_0시_KST다() {
        assertThat(MileMapStatus.closesAt(OPENS_AT)).isEqualTo(CLOSES_AT);
        assertThat(MileMapStatus.closesAt(Instant.parse("2027-12-24T15:00:00Z"))) // 내년 시즌도 하드코딩 없이
                .isEqualTo(Instant.parse("2027-12-31T15:00:00Z"));
    }

    @Test
    void 오픈_1초_전까지는_편지가_있어도_COLLECTING() {
        assertThat(MileMapStatus.of(OPENS_AT.minusSeconds(1), OPENS_AT, 3, 0)).isEqualTo(COLLECTING);
    }

    @Test
    void 오픈_시각부터_안_연_편지가_있으면_READY_TO_OPEN() {
        assertThat(MileMapStatus.of(OPENS_AT, OPENS_AT, 3, 0)).isEqualTo(READY_TO_OPEN);
        assertThat(MileMapStatus.of(OPENS_AT, OPENS_AT, 3, 2)).isEqualTo(READY_TO_OPEN);
    }

    @Test
    void 편지가_0통이면_OPENED가_아니라_READY_TO_OPEN() {
        assertThat(MileMapStatus.of(OPENS_AT, OPENS_AT, 0, 0)).isEqualTo(READY_TO_OPEN);
    }

    @Test
    void 센_편지를_모두_열면_OPENED() {
        assertThat(MileMapStatus.of(OPENS_AT.plusSeconds(60), OPENS_AT, 3, 3)).isEqualTo(OPENED);
    }

    @Test
    void 시즌_종료_1초_전까지는_닫히지_않고_종료_시각부터는_무엇보다_CLOSED가_먼저다() {
        assertThat(MileMapStatus.of(CLOSES_AT.minusSeconds(1), OPENS_AT, 3, 3)).isEqualTo(OPENED);
        assertThat(MileMapStatus.of(CLOSES_AT, OPENS_AT, 3, 3)).isEqualTo(CLOSED);
        assertThat(MileMapStatus.of(CLOSES_AT, OPENS_AT, 0, 0)).isEqualTo(CLOSED);
    }
}
