package com.example.demo.reward.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RewardRulesTest {

    @Test
    void 종류는_0에서_3사이이고_프론트_landmarkKind와_같은_식이다() {
        for (String code : new String[] {"11110", "26350", "11440", "28720", "52111"}) {
            int n = Integer.parseInt(code);
            int expected = (n ^ (n >>> 4)) % 4; // 프론트 landmarkKind(code)와 같은 식
            assertThat(RewardRules.kindOf(code)).isEqualTo(expected).isBetween(0, 3);
        }
    }
}
