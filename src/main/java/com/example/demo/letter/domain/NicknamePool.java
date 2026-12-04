package com.example.demo.letter.domain;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

/** 마일맵 편지의 보낸 사람 닉네임 풀. 같은 마일맵 안에서 겹치지 않게 무작위로 뽑는다. */
public final class NicknamePool {

    public static final List<String> NAMES = List.of(
            "커비", "소니", "미니", "감자", "신지", "에디", "카일", "카티", "해나", "훈", "데이빗", "미아",
            "옴마", "감야", "우찬", "카본", "상현", "지니", "뚜뚜", "쳇쳇", "스카이", "테리", "도리", "로보", "아크");

    private NicknamePool() {}

    /**
     * 이미 쓰인 닉네임({@code used})에 없는 이름 중 하나를 무작위로 고른다.
     * 풀을 다 썼으면(편지 수 제한이 없어서) 이미 쓰인 이름에서도 고르되, 다시 뽑기라면 지금 이름({@code current})은 뺀다.
     * 번호는 붙이지 않는다. 새로 만들 때는 {@code current}를 null로 준다.
     */
    public static String pick(Collection<String> used, String current, RandomGenerator random) {
        Set<String> taken = Set.copyOf(used);
        List<String> free = NAMES.stream().filter(name -> !taken.contains(name)).toList();
        List<String> candidates = free.isEmpty() ? NAMES.stream().filter(name -> !name.equals(current)).toList() : free;
        return candidates.get(random.nextInt(candidates.size()));
    }
}
