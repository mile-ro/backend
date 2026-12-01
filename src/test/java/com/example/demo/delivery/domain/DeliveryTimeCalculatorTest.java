package com.example.demo.delivery.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.delivery.exception.DeliveryErrorCode;
import com.example.demo.delivery.exception.DeliveryException;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.exception.ErrorCode;
import com.example.demo.sigungu.Sigungu;
import com.example.demo.sigungu.SigunguCatalog;
import com.example.demo.sigungu.exception.SigunguErrorCode;
import com.example.demo.sigungu.exception.SigunguException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 공식: 소요 시간 = min(max(30분, 거리km × 10분), 2.3일(3312분)), 거리는 하버사인 직선거리.
 * 공식 검증은 적도 위 가짜 좌표를 쓴다. 적도에서 경도 1° ≈ 111.2km 이다.
 */
class DeliveryTimeCalculatorTest {

    private static final Instant BASE_TIME = Instant.parse("2026-12-02T12:00:00Z"); // 받는 사람이 위치를 입력한 시각
    private static final Duration MIN = Duration.ofMinutes(30);
    private static final Duration MAX = Duration.ofMinutes(3312); // 2.3일

    // 가짜 시군구: 같은 위도(0), 경도만 다름
    private static final Sigungu ORIGIN = new Sigungu("00001", "기준", 0.0, 0.0);
    private static final Sigungu NEAR = new Sigungu("00002", "아주 가까움", 0.0, 0.01);   // 약 1.1km → 11분 → 최소 30분 적용
    private static final Sigungu MID = new Sigungu("00003", "중간", 0.0, 0.5);          // 약 55.6km → 약 556분
    private static final Sigungu FAR = new Sigungu("00004", "아주 멀음", 0.0, 5.0);     // 약 556km → 5560분 → 상한 적용

    private final DeliveryTimeCalculator fake =
            new DeliveryTimeCalculator(SigunguCatalog.of(List.of(ORIGIN, NEAR, MID, FAR)));

    @Nested
    class travelTime {

        @Test
        void 같은_시군구는_최소_30분() {
            assertThat(fake.travelTime("00001", "00001")).isEqualTo(MIN);
        }

        @Test
        void 거리가_가까워_10분_단위_계산이_30분_미만이면_30분() {
            assertThat(fake.travelTime("00001", "00002")).isEqualTo(MIN);
        }

        @Test
        void 중간_거리는_1km당_10분() {
            Duration time = fake.travelTime("00001", "00003");

            assertThat(time).isBetween(Duration.ofMinutes(550), Duration.ofMinutes(562));
        }

        @Test
        void 방향을_바꿔도_같은_시간() {
            assertThat(fake.travelTime("00003", "00001")).isEqualTo(fake.travelTime("00001", "00003"));
        }

        @Test
        void 너무_멀면_상한_2점3일() {
            assertThat(fake.travelTime("00001", "00004")).isEqualTo(MAX);
        }

        @Test
        void 실제_데이터_서울_중구에서_부산_중구는_약_328km라_약_54시간() {
            DeliveryTimeCalculator real = new DeliveryTimeCalculator(SigunguCatalog.fromClasspath());

            Duration time = real.travelTime("11140", "26110");

            assertThat(time).isBetween(Duration.ofMinutes(3250), Duration.ofMinutes(3300));
        }

        @Test
        void 실제_데이터_서울에서_제주는_상한에_걸린다() {
            DeliveryTimeCalculator real = new DeliveryTimeCalculator(SigunguCatalog.fromClasspath());

            assertThat(real.travelTime("11140", "50110")).isEqualTo(MAX);
        }

        @Test
        void 최소_시간_경계_3km_미만은_30분이고_3km를_넘으면_30분을_넘는다() {
            DeliveryTimeCalculator calc = calculatorWithPointsAtKm(2.9, 3.1);

            assertThat(calc.travelTime("00001", "10000")).isEqualTo(MIN);                       // 2.9km → 29분 → 30분
            assertThat(calc.travelTime("00001", "10001"))                                       // 3.1km → 31분
                    .isBetween(Duration.ofSeconds(1850), Duration.ofSeconds(1870));
        }

        @Test
        void 최대_시간_경계_상한_직전은_그대로이고_넘으면_상한이다() {
            DeliveryTimeCalculator calc = calculatorWithPointsAtKm(331.0, 331.5);

            assertThat(calc.travelTime("00001", "10000"))                                       // 331.0km → 3310분
                    .isBetween(Duration.ofMinutes(3309), Duration.ofMinutes(3311));
            assertThat(calc.travelTime("00001", "10001")).isEqualTo(MAX);                       // 331.5km → 3315분 → 상한
        }

        @Test
        void 출발_코드가_없으면_UNKNOWN_SIGUNGU_CODE() {
            assertSigunguCode(() -> fake.travelTime("99999", "00001"), SigunguErrorCode.UNKNOWN_SIGUNGU_CODE);
        }

        @Test
        void 도착_코드가_없으면_UNKNOWN_SIGUNGU_CODE() {
            assertSigunguCode(() -> fake.travelTime("00001", "99999"), SigunguErrorCode.UNKNOWN_SIGUNGU_CODE);
        }

        @Test
        void 코드가_null이면_UNKNOWN_SIGUNGU_CODE() {
            assertSigunguCode(() -> fake.travelTime(null, "00001"), SigunguErrorCode.UNKNOWN_SIGUNGU_CODE);
            assertSigunguCode(() -> fake.travelTime("00001", null), SigunguErrorCode.UNKNOWN_SIGUNGU_CODE);
        }
    }

    @Nested
    class calculateArrivedAt {

        @Test
        void 기준_시각에_소요_시간을_더한다() {
            Instant arrivedAt = fake.calculateArrivedAt("00001", "00001", BASE_TIME);

            assertThat(arrivedAt).isEqualTo(BASE_TIME.plus(MIN));
        }

        @Test
        void 상한이_적용된_도착_시각() {
            Instant arrivedAt = fake.calculateArrivedAt("00001", "00004", BASE_TIME);

            assertThat(arrivedAt).isEqualTo(BASE_TIME.plus(MAX));
        }

        @Test
        void 기준_시각이_null이면_BASE_TIME_REQUIRED() {
            assertThatThrownBy(() -> fake.calculateArrivedAt("00001", "00001", null))
                    .isInstanceOf(DeliveryException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(DeliveryErrorCode.BASE_TIME_REQUIRED);
        }

        @Test
        void 없는_코드면_UNKNOWN_SIGUNGU_CODE() {
            assertSigunguCode(() -> fake.calculateArrivedAt("99999", "00001", BASE_TIME),
                    SigunguErrorCode.UNKNOWN_SIGUNGU_CODE);
        }
    }

    private static final double KM_PER_DEGREE = 111.195; // 적도에서 경도 1°

    /** ORIGIN(00001)에서 각각 주어진 km만큼 떨어진 점을 만든다. 코드는 10000, 10001, ... 순서. */
    private static DeliveryTimeCalculator calculatorWithPointsAtKm(double... kms) {
        java.util.ArrayList<Sigungu> points = new java.util.ArrayList<>(List.of(ORIGIN));
        for (int i = 0; i < kms.length; i++) {
            points.add(new Sigungu("1000" + i, "경계" + i, 0.0, kms[i] / KM_PER_DEGREE));
        }
        return new DeliveryTimeCalculator(SigunguCatalog.of(points));
    }

    private void assertSigunguCode(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(SigunguException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
