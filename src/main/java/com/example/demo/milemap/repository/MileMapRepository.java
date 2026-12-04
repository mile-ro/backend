package com.example.demo.milemap.repository;

import com.example.demo.milemap.domain.MileMap;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MileMapRepository extends JpaRepository<MileMap, Long> {

    Optional<MileMap> findByPublicId(UUID publicId);
}
