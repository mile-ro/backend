package com.example.demo.letter.repository;

import java.time.Instant;

/** 마일맵 보기용 「바뀌었나」 확인값. 센 편지 수, 가장 늦은 수정 시각, 열린 편지 수. */
public record MapStamp(long count, Instant maxUpdatedAt, long opened) {}
