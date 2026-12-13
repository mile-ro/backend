package com.example.demo.reward.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.reward.domain.RewardGrant;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 같은 사용자가 같은 보상 종류를 두 번 받지 못하는지, 다른 종류는 받을 수 있는지 진짜 DB로 확인한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RewardGrantRepositoryDbTest {

    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");

    @Autowired RewardGrantRepository grants;
    @Autowired JdbcTemplate jdbc;

    private long newUser() {
        return jdbc.queryForObject(
                "INSERT INTO users (created_at) VALUES (now()) RETURNING user_id", Long.class);
    }

    @Test
    void 같은_사용자와_같은_종류는_두_번_저장되지_않는다() {
        long user = newUser();
        grants.saveAndFlush(new RewardGrant(user, "SNOWMAN", null, NOW));

        assertThatThrownBy(() -> grants.saveAndFlush(new RewardGrant(user, "SNOWMAN", null, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 같은_사용자라도_다른_종류는_저장되고_조회된다() {
        long user = newUser();
        grants.saveAndFlush(new RewardGrant(user, "SNOWMAN", null, NOW));
        grants.saveAndFlush(new RewardGrant(user, "CABIN", null, NOW));

        assertThat(grants.findByUserIdAndRewardKind(user, "CABIN")).isPresent();
        assertThat(grants.findByUserIdAndRewardKind(user, "TREE")).isEmpty();
    }
}
