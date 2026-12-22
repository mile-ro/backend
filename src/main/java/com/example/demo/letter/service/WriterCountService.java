package com.example.demo.letter.service;

import com.example.demo.letter.repository.LetterRepository;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;

/** 편지를 봉인까지 마친 사람 수. 로그인 없이 부를 수 있어서, 요청이 몰려도 집계는 서버마다 1분에 한 번만 한다. */
@Service
public class WriterCountService {

    private static final Duration CACHE_TTL = Duration.ofMinutes(1);

    private final LetterRepository letters;
    private final Cache<String, Long> cache;

    public WriterCountService(LetterRepository letters, Clock clock) {
        this.letters = letters;
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(CACHE_TTL)
                .ticker(() -> TimeUnit.MILLISECONDS.toNanos(clock.millis()))
                .build();
    }

    /** 만료된 순간 몰린 요청은 한 요청의 집계를 같이 기다린다. 집계가 실패하면 캐시에 남지 않는다. */
    public long count() {
        return cache.get("writers", key -> letters.countSealedWriters());
    }
}
