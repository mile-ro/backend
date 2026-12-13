package com.example.demo.milemap.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.milemap.exception.MileMapErrorCode;
import com.example.demo.milemap.exception.MileMapException;
import java.util.List;
import org.junit.jupiter.api.Test;

class RailwayTest {

    private static final List<List<Double>> SQUARE = List.of(
            List.of(0.0, 0.0), List.of(1.0, 0.0), List.of(1.0, 1.0), List.of(0.0, 1.0));

    @Test
    void 빈_경로와_네_점_이상의_경로는_통과한다() {
        assertThat(Railway.validated(new Railway(List.of())).points()).isEmpty();
        assertThat(Railway.validated(new Railway(SQUARE)).points()).hasSize(4);
    }

    @Test
    void 잘못된_경로는_RAILWAY_INVALID로_거절한다() {
        assertInvalid(new Railway(null));
        assertInvalid(new Railway(List.of(List.of(0.0, 0.0), List.of(1.0, 1.0)))); // 세 점 미만(두 점)
        assertInvalid(new Railway(List.of(List.of(0.0), List.of(1.0), List.of(1.0, 1.0), List.of(0.0, 1.0)))); // 좌표 개수
        assertInvalid(new Railway(List.of(List.of(Double.NaN, 0.0), List.of(1.0, 0.0), List.of(1.0, 1.0), List.of(0.0, 1.0))));
        assertInvalid(new Railway(List.of(List.of(11.0, 0.0), List.of(1.0, 0.0), List.of(1.0, 1.0), List.of(0.0, 1.0))));
    }

    private static void assertInvalid(Railway raw) {
        assertThatThrownBy(() -> Railway.validated(raw))
                .isInstanceOf(MileMapException.class)
                .extracting("errorCode")
                .isEqualTo(MileMapErrorCode.RAILWAY_INVALID);
    }
}
