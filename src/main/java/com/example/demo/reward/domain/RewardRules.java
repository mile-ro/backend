package com.example.demo.reward.domain;

/**
 * 개봉 보상 규칙. 편지의 출발 시군구 코드로 랜드마크 종류(0~3)를 정하고, 사용자당 종류별로 첫 개봉에 한 번만 준다.
 * 종류 계산식은 프론트 entities/christmas-map/landmark.ts의 landmarkKind와 같아야 한다.
 */
public final class RewardRules {

    public static final int KIND_COUNT = 4;

    private RewardRules() {}

    public static int kindOf(String sigunguCode) {
        int n = Integer.parseInt(sigunguCode);
        return (n ^ (n >>> 4)) % KIND_COUNT;
    }
}
