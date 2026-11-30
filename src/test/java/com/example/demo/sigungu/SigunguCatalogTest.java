package com.example.demo.sigungu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.global.exception.BusinessException;
import com.example.demo.sigungu.exception.SigunguErrorCode;
import com.example.demo.sigungu.exception.SigunguException;
import java.util.List;
import org.junit.jupiter.api.Test;

class SigunguCatalogTest {

    @Test
    void 클래스패스_CSV에서_256개를_읽는다() { // 2026-10 기준 스냅샷. 데이터를 갱신하면 이 숫자도 함께 바꾼다.
        SigunguCatalog catalog = SigunguCatalog.fromClasspath();

        assertThat(catalog.size()).isEqualTo(256);
    }

    @Test
    void 최신_행정구역_코드로_조회된다() {
        SigunguCatalog catalog = SigunguCatalog.fromClasspath();

        assertThat(catalog.find("51110").name()).isEqualTo("춘천시");       // 강원특별자치도 (옛 42110)
        assertThat(catalog.find("52111").name()).isEqualTo("전주시완산구"); // 전북특별자치도 (옛 45111)
        assertThat(catalog.find("27720").name()).isEqualTo("군위군");       // 대구 편입 (옛 경북 47720)
        assertThat(catalog.find("28177").name()).isEqualTo("미추홀구");     // 옛 인천 남구 28170
        assertThat(catalog.find("28125").name()).isEqualTo("제물포구");     // 2026-07 신설
    }

    @Test
    void 개편으로_사라진_옛_코드는_UNKNOWN_SIGUNGU_CODE() {
        SigunguCatalog catalog = SigunguCatalog.fromClasspath();

        for (String oldCode : List.of("42110", "45111", "47720", "28170", "28110")) {
            assertCode(() -> catalog.find(oldCode), SigunguErrorCode.UNKNOWN_SIGUNGU_CODE);
        }
    }

    @Test
    void 코드로_시군구를_찾는다() {
        SigunguCatalog catalog = SigunguCatalog.fromClasspath();

        Sigungu jongno = catalog.find("11110");

        assertThat(jongno.code()).isEqualTo("11110");
        assertThat(jongno.name()).isEqualTo("종로구");
        assertThat(jongno.latitude()).isBetween(37.5, 37.7);
        assertThat(jongno.longitude()).isBetween(126.9, 127.1);
    }

    @Test
    void of로_직접_만든_목록도_조회된다() {
        SigunguCatalog catalog = SigunguCatalog.of(List.of(new Sigungu("00001", "테스트", 0.0, 0.0)));

        assertThat(catalog.find("00001").name()).isEqualTo("테스트");
    }

    @Test
    void 없는_코드면_UNKNOWN_SIGUNGU_CODE() {
        SigunguCatalog catalog = SigunguCatalog.fromClasspath();

        assertCode(() -> catalog.find("99999"), SigunguErrorCode.UNKNOWN_SIGUNGU_CODE);
    }

    @Test
    void null_코드면_UNKNOWN_SIGUNGU_CODE() {
        SigunguCatalog catalog = SigunguCatalog.fromClasspath();

        assertCode(() -> catalog.find(null), SigunguErrorCode.UNKNOWN_SIGUNGU_CODE);
    }

    private void assertCode(Runnable action, SigunguErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(SigunguException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
