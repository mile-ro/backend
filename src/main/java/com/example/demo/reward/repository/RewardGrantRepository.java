package com.example.demo.reward.repository;

import com.example.demo.reward.domain.RewardGrant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RewardGrantRepository extends JpaRepository<RewardGrant, Long> {

    Optional<RewardGrant> findByUserIdAndRewardKind(Long userId, String rewardKind);
}
