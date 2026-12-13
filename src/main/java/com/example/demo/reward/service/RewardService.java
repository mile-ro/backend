package com.example.demo.reward.service;

import com.example.demo.reward.domain.RewardGrant;
import com.example.demo.reward.domain.RewardRules;
import com.example.demo.reward.repository.RewardGrantRepository;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 첫 개봉 보상을 한 번만 기록한다. 이미 받은 종류면 아무것도 주지 않는다. */
@Service
@RequiredArgsConstructor
public class RewardService {

    private final RewardGrantRepository grants;

    /** 방금 지급된 종류(0~3)를 돌려준다. 이미 받았으면 empty. */
    public Optional<Integer> grantFirstOpen(long userId, long letterId, String departureSigunguCode, Instant now) {
        int kind = RewardRules.kindOf(departureSigunguCode);
        String key = String.valueOf(kind);
        if (grants.findByUserIdAndRewardKind(userId, key).isPresent()) return Optional.empty();
        grants.save(new RewardGrant(userId, key, letterId, now));
        return Optional.of(kind);
    }
}
