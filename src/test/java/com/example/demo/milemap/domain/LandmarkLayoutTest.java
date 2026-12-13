package com.example.demo.milemap.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.milemap.domain.LandmarkLayout.Placement;
import com.example.demo.milemap.exception.MileMapErrorCode;
import com.example.demo.milemap.exception.MileMapException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LandmarkLayoutTest {

    private static final Placement OK = new Placement("11110", 3, 1);

    @Test
    void 올바른_배치는_그대로_통과한다() {
        LandmarkLayout layout = LandmarkLayout.validated(
                new LandmarkLayout(Map.of("0", OK, "3", new Placement("26350", null, 0)), List.of("0", "3")));

        assertThat(layout.placements()).hasSize(2);
        assertThat(layout.grown()).containsExactly("0", "3");
    }

    @Test
    void 잘못된_값은_LANDMARK_LAYOUT_INVALID로_거절한다() {
        assertInvalid(new LandmarkLayout(Map.of("4", OK), List.of()));                       // 없는 종류
        assertInvalid(new LandmarkLayout(Map.of("0", new Placement("1234", 1, 0)), List.of())); // 시군구 코드 모양
        assertInvalid(new LandmarkLayout(Map.of("0", new Placement("11110", 1000, 0)), List.of())); // 칸 번호 상한
        assertInvalid(new LandmarkLayout(Map.of("0", new Placement("11110", 1, 4)), List.of())); // 회전 4
        assertInvalid(new LandmarkLayout(Map.of(), List.of("0", "0")));                      // 성장 중복
        assertInvalid(new LandmarkLayout(Map.of(), List.of("9")));                           // 없는 종류 성장
        assertInvalid(new LandmarkLayout(null, List.of()));                                  // 빠진 값
    }

    private static void assertInvalid(LandmarkLayout raw) {
        assertThatThrownBy(() -> LandmarkLayout.validated(raw))
                .isInstanceOfSatisfying(MileMapException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(MileMapErrorCode.LANDMARK_LAYOUT_INVALID));
    }
}
