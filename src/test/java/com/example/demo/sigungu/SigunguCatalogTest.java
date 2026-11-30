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
    void 클래스패스_CSV에서_250개를_읽는다() {
        SigunguCatalog catalog = SigunguCatalog.fromClasspath();

        assertThat(catalog.size()).isEqualTo(250);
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
