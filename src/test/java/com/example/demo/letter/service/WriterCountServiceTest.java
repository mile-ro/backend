package com.example.demo.letter.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.example.demo.letter.repository.LetterRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** 1분 캐시만 확인한다(DB 없이). 누구를 세는지는 WriterCountFlowTest. */
class WriterCountServiceTest {

    private static final long T0 = Instant.parse("2026-12-22T00:00:00Z").toEpochMilli();
    private static final long MINUTE = Duration.ofMinutes(1).toMillis();

    @Test
    void 일_분_동안은_같은_값을_주고_지나면_다시_센다() {
        LetterRepository letters = mock(LetterRepository.class);
        Clock clock = mock(Clock.class);
        given(clock.millis()).willReturn(T0);
        given(letters.countSealedWriters()).willReturn(1L, 2L);
        WriterCountService service = new WriterCountService(letters, clock);

        assertThat(service.count()).isEqualTo(1);
        given(clock.millis()).willReturn(T0 + MINUTE - 1);
        assertThat(service.count()).isEqualTo(1);
        given(clock.millis()).willReturn(T0 + MINUTE);
        assertThat(service.count()).isEqualTo(2);
    }
}
