package com.example.demo.letter.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NicknamePoolTest {

    private final Random random = new Random(42);

    @Test
    void 풀은_25개이고_겹치지_않으며_닉네임_길이_제한을_지킨다() {
        assertThat(NicknamePool.NAMES).hasSize(25).doesNotHaveDuplicates().contains("아크", "카일", "커비");
        assertThat(NicknamePool.NAMES).allSatisfy(n -> assertThat(n.length()).isBetween(1, 20));
    }

    @Test
    void 아무것도_안_썼으면_풀_안의_이름을_고른다() {
        for (int i = 0; i < 50; i++) {
            assertThat(NicknamePool.pick(List.of(), random)).isIn(NicknamePool.NAMES);
        }
    }

    @Test
    void 이미_쓰인_이름은_고르지_않는다() {
        Set<String> used = new HashSet<>(NicknamePool.NAMES);
        used.remove("아크"); // 아크만 남김

        for (int i = 0; i < 20; i++) {
            assertThat(NicknamePool.pick(used, random)).isEqualTo("아크");
        }
    }

    @Test
    void 풀을_다_쓰면_번호_없이_풀_안의_이름을_다시_고른다() {
        for (int i = 0; i < 50; i++) {
            assertThat(NicknamePool.pick(NicknamePool.NAMES, random)).isIn(NicknamePool.NAMES);
        }
    }

    @Test
    void 여러_번_뽑으면_이름이_골고루_나온다() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 400; i++) seen.add(NicknamePool.pick(List.of(), random));

        assertThat(seen).hasSizeGreaterThan(20);
    }
}
