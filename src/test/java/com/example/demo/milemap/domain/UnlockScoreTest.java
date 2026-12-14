package com.example.demo.milemap.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.milemap.domain.UnlockScore.Sent;
import com.example.demo.sigungu.SigunguCatalog;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 시·군 묶음 표는 프론트 unlock.ts 의 cityKey 와 같은 값이어야 한다. */
class UnlockScoreTest {

    private static final SigunguCatalog CATALOG = SigunguCatalog.fromClasspath();

    private static int score(Sent... sent) {
        return UnlockScore.of(List.of(sent), CATALOG);
    }

    @Test
    void 편지가_없으면_0점() {
        assertThat(score()).isZero();
    }

    @Test
    void 서울_구는_모두_합쳐_1곳() {
        assertThat(score(new Sent(1L, "11110"), new Sent(2L, "11680"))).isEqualTo(1);
    }

    @Test
    void 수원시_구는_합치고_제주시와_서귀포시는_따로() {
        assertThat(score(new Sent(1L, "41111"), new Sent(2L, "41113"))).isEqualTo(1);
        assertThat(score(new Sent(1L, "50110"), new Sent(2L, "50130"))).isEqualTo(2);
    }

    @Test
    void 광역시_안의_군은_따로_센다() {
        assertThat(score(new Sent(1L, "26710"), new Sent(2L, "26110"))).isEqualTo(2); // 기장군 + 부산 구
        assertThat(score(new Sent(1L, "28710"), new Sent(2L, "28185"))).isEqualTo(2); // 강화군 + 인천 구
    }

    @Test
    void 광주_구는_합치고_전남_군은_따로() {
        assertThat(score(new Sent(1L, "12210"), new Sent(2L, "12870"))).isEqualTo(2); // 광주 동구 + 신안군
    }

    @Test
    void 출발_지역이_없는_편지는_세지_않는다() {
        assertThat(score(new Sent(1L, null), new Sent(2L, "11110"))).isEqualTo(1);
    }

    @Test
    void 한_시군에서_서로_다른_보낸_사람_10명이면_보너스_1점() {
        assertThat(score(sentFrom(9, "11110"))).isEqualTo(1);
        assertThat(score(sentFrom(10, "11110"))).isEqualTo(2);
    }

    @Test
    void 같은_사람이_여러_통_보내도_한_명으로_센다() {
        List<Sent> same = new ArrayList<>();
        for (int i = 0; i < 20; i++) same.add(new Sent(1L, "11110"));
        assertThat(UnlockScore.of(same, CATALOG)).isEqualTo(1);
    }

    @Test
    void 보너스는_시군당_한_번만() {
        assertThat(score(sentFrom(25, "11110"))).isEqualTo(2);
    }

    private static Sent[] sentFrom(int senders, String code) {
        Sent[] out = new Sent[senders];
        for (int i = 0; i < senders; i++) out[i] = new Sent((long) i + 1, code);
        return out;
    }
}
