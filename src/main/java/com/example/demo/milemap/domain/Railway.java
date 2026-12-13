package com.example.demo.milemap.domain;

import static com.example.demo.milemap.exception.MileMapErrorCode.RAILWAY_INVALID;

import com.example.demo.milemap.exception.MileMapException;
import java.util.List;

/**
 * 기찻길 경로. 점은 섬 좌표([x, z])의 순서대로 이어진다. 요청으로 받은 값은 {@link #validated}를 거쳐야 저장된다.
 */
public record Railway(List<List<Double>> points) {

    public static final Railway EMPTY = new Railway(List.of());

    /** 점 개수 하한·상한. 상한은 편집 UI가 과하게 복잡해지지 않도록 둔 값. */
    private static final int MIN_POINTS = 4;
    private static final int MAX_POINTS = 24;
    /** 섬 좌표 절댓값 상한. 섬이 이 범위 밖으로 나가지 않는다. */
    private static final double COORD_MAX = 10.0;

    public static Railway validated(Railway raw) {
        if (raw == null || raw.points() == null) throw invalid();
        int n = raw.points().size();
        if (n != 0 && (n < MIN_POINTS || n > MAX_POINTS)) throw invalid();
        for (List<Double> point : raw.points()) {
            if (point == null || point.size() != 2) throw invalid();
            for (Double v : point) {
                if (v == null || !Double.isFinite(v) || Math.abs(v) > COORD_MAX) throw invalid();
            }
        }
        return new Railway(raw.points().stream().map(List::copyOf).toList());
    }

    private static MileMapException invalid() {
        return new MileMapException(RAILWAY_INVALID);
    }
}
