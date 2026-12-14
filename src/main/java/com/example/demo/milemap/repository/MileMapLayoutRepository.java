package com.example.demo.milemap.repository;

import com.example.demo.milemap.domain.MileMapLayout;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MileMapLayoutRepository extends JpaRepository<MileMapLayout, Long> {

    /** 없으면 넣고 있으면 덮어쓴다. 같은 마일맵에 첫 저장이 동시에 와도 기본키 중복으로 실패하지 않는다. */
    @Modifying
    @Query(value = """
            INSERT INTO milemap_layouts (map_id, layout, updated_at)
            VALUES (:mapId, CAST(:layout AS jsonb), :now)
            ON CONFLICT (map_id) DO UPDATE SET layout = EXCLUDED.layout, updated_at = EXCLUDED.updated_at
            """, nativeQuery = true)
    void upsert(@Param("mapId") Long mapId, @Param("layout") String layout, @Param("now") Instant now);
}
