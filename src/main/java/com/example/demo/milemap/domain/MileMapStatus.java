package com.example.demo.milemap.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;

/**
 * 마일맵 상태. 저장하지 않고 지금 시각과 「센 편지」로 그때그때 계산한다.
 * 센 편지 = 봉인(SEALED)됐고 주인이 숨기지 않은 편지.
 */
public enum MileMapStatus {
    COLLECTING,
    READY_TO_OPEN,
    OPENED,
    CLOSED;

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /**
     * 위에서부터 먼저 맞는 것: CLOSED(시즌 종료 뒤) → COLLECTING(오픈 전) → OPENED(1통 이상이고 모두 열림) → READY_TO_OPEN.
     * 0통이면 READY_TO_OPEN이고, 프론트가 letterCount=0으로 「도착한 편지가 없어요」를 고른다.
     */
    public static MileMapStatus of(Instant now, Instant opensAt, int letterCount, int openedCount) {
        if (!now.isBefore(closesAt(opensAt))) return CLOSED;
        if (now.isBefore(opensAt)) return COLLECTING;
        if (letterCount > 0 && openedCount == letterCount) return OPENED;
        return READY_TO_OPEN;
    }

    /** 시즌 종료 = 오픈한 해의 다음 해 1/1 00:00 KST (12/31 24시). */
    public static Instant closesAt(Instant opensAt) {
        int year = opensAt.atZone(KST).getYear();
        return LocalDate.of(year + 1, Month.JANUARY, 1).atStartOfDay(KST).toInstant();
    }
}
