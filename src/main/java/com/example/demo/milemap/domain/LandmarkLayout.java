package com.example.demo.milemap.domain;

import static com.example.demo.milemap.exception.MileMapErrorCode.LANDMARK_LAYOUT_INVALID;

import com.example.demo.milemap.exception.MileMapException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 장식 배치 값. placements의 키는 랜드마크 종류("0"~"3"), grown은 한 번이라도 놓아서 자란 종류.
 * 요청으로 받은 값은 {@link #validated}를 거쳐야 저장된다.
 */
public record LandmarkLayout(Map<String, Placement> placements, List<String> grown) {

    /** 한 종류가 놓인 자리. site는 격자 칸 번호(없으면 null), turn은 90도 회전 횟수(0~3). */
    public record Placement(String code, Integer site, int turn) {}

    public static final LandmarkLayout EMPTY = new LandmarkLayout(Map.of(), List.of());

    private static final Set<String> KINDS = Set.of("0", "1", "2", "3");
    private static final Pattern SIGUNGU_CODE = Pattern.compile("^\\d{5}$");
    /** 격자 칸 번호 상한. 격자 크기를 바꾸면 같이 올린다. */
    private static final int SITE_MAX = 999;

    public static LandmarkLayout validated(LandmarkLayout raw) {
        if (raw == null || raw.placements() == null || raw.grown() == null) throw invalid();
        for (Map.Entry<String, Placement> entry : raw.placements().entrySet()) {
            Placement p = entry.getValue();
            if (!KINDS.contains(entry.getKey()) || p == null) throw invalid();
            if (p.code() == null || !SIGUNGU_CODE.matcher(p.code()).matches()) throw invalid();
            if (p.site() != null && (p.site() < 0 || p.site() > SITE_MAX)) throw invalid();
            if (p.turn() < 0 || p.turn() > 3) throw invalid();
        }
        if (raw.grown().size() > KINDS.size() || !KINDS.containsAll(raw.grown())
                || new HashSet<>(raw.grown()).size() != raw.grown().size()) {
            throw invalid();
        }
        return new LandmarkLayout(Map.copyOf(raw.placements()), List.copyOf(raw.grown()));
    }

    private static MileMapException invalid() {
        return new MileMapException(LANDMARK_LAYOUT_INVALID);
    }
}
