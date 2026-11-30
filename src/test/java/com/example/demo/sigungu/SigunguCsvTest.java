package com.example.demo.sigungu;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** resources/sigungu.csv 자체가 깨지지 않았는지(데이터를 갱신할 때를 대비) 확인한다. */
class SigunguCsvTest {

    private static List<String[]> rows() throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                SigunguCsvTest.class.getResourceAsStream("/sigungu.csv"), StandardCharsets.UTF_8))) {
            return reader.lines().skip(1).filter(l -> !l.isBlank()).map(l -> l.split(",", -1)).toList();
        }
    }

    @Test
    void 모든_행은_4개_칸이고_코드는_5자리_숫자이며_이름은_비어있지_않다() throws Exception {
        assertThat(rows()).allSatisfy(c -> {
            assertThat(c).hasSize(4);
            assertThat(c[0]).matches("\\d{5}");
            assertThat(c[1]).isNotBlank();
        });
    }

    @Test
    void 코드는_중복이_없다() throws Exception {
        Set<String> codes = new HashSet<>();

        assertThat(rows()).allSatisfy(c -> assertThat(codes.add(c[0])).as("중복 코드 " + c[0]).isTrue());
    }

    @Test
    void 모든_좌표는_한반도_범위_안이다() throws Exception {
        assertThat(rows()).allSatisfy(c -> {
            assertThat(Double.parseDouble(c[2])).as(c[0] + " 위도").isBetween(33.0, 39.0);
            assertThat(Double.parseDouble(c[3])).as(c[0] + " 경도").isBetween(124.0, 132.0);
        });
    }
}
