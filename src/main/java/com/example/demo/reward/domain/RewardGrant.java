package com.example.demo.reward.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 사용자가 받은 개봉 보상 한 건. (사용자, 보상 종류)당 한 번만 저장된다. */
@Entity
@Table(name = "reward_grants")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RewardGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "grant_id")
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "reward_kind", nullable = false, length = 32)
    private String rewardKind;

    @Column(name = "letter_id")
    private Long letterId;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt;

    public RewardGrant(Long userId, String rewardKind, Long letterId, Instant grantedAt) {
        this.userId = userId;
        this.rewardKind = rewardKind;
        this.letterId = letterId;
        this.grantedAt = grantedAt;
    }
}
