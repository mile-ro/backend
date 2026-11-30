package com.example.demo.delivery.domain;

import static com.example.demo.delivery.exception.DeliveryErrorCode.BASE_TIME_REQUIRED;

import com.example.demo.delivery.exception.DeliveryException;
import com.example.demo.sigungu.Sigungu;
import com.example.demo.sigungu.SigunguCatalog;
import java.time.Duration;
import java.time.Instant;

/** 소요 시간 = min(max(30분, 거리km × 10분), 2.3일). 거리는 하버사인 직선거리. */
public class DeliveryTimeCalculator {

    private static final double EARTH_RADIUS_KM = 6371.0;
    private static final long SECONDS_PER_KM = 600; // 1km당 10분
    private static final Duration MIN = Duration.ofMinutes(30);
    private static final Duration MAX = Duration.ofMinutes(3312); // 2.3일

    private final SigunguCatalog catalog;

    public DeliveryTimeCalculator(SigunguCatalog catalog) {
        this.catalog = catalog;
    }

    public Instant calculateArrivedAt(String departureCode, String arrivalCode, Instant baseTime) {
        if (baseTime == null) {
            throw new DeliveryException(BASE_TIME_REQUIRED);
        }
        return baseTime.plus(travelTime(departureCode, arrivalCode));
    }

    public Duration travelTime(String departureCode, String arrivalCode) {
        double km = distanceKm(catalog.find(departureCode), catalog.find(arrivalCode));
        Duration time = Duration.ofSeconds(Math.round(km * SECONDS_PER_KM));
        if (time.compareTo(MIN) < 0) return MIN;
        if (time.compareTo(MAX) > 0) return MAX;
        return time;
    }

    private static double distanceKm(Sigungu a, Sigungu b) {
        double dLat = Math.toRadians(b.latitude() - a.latitude());
        double dLon = Math.toRadians(b.longitude() - a.longitude());
        double h = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(a.latitude())) * Math.cos(Math.toRadians(b.latitude()))
                * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.sqrt(h));
    }
}
