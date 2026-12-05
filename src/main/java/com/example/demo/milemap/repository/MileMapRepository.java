package com.example.demo.milemap.repository;

import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MileMapRepository extends JpaRepository<MileMap, Long> {

    /** 관리 토큰 원문은 저장하지 않으므로 해시로만 찾는다. */
    Optional<MileMap> findByManageTokenHash(String manageTokenHash);

    /** API의 milemapId(UUID)로 찾는다. 내부 번호(map_id)는 밖으로 내보내지 않는다. */
    Optional<MileMap> findByPublicId(UUID publicId);

    boolean existsByOwnerIdAndKind(Long ownerId, MileMapKind kind);
    /** 내 마일맵 찾기. PERSONAL은 주인당 하나(maps_one_personal_per_owner)라서 Optional로 충분하다. */
    Optional<MileMap> findByOwner_IdAndKind(Long ownerId, MileMapKind kind);
}
