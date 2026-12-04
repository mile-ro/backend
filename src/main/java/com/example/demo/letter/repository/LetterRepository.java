package com.example.demo.letter.repository;

import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LetterRepository extends JpaRepository<Letter, Long> {

    /** 쓰던 초안 재사용용. */
    Optional<Letter> findFirstBySenderIdAndMileMapIdAndStatusOrderByIdDesc(Long senderId, Long mapId, LetterStatus status);

    /** 같은 마일맵에서 이미 쓴 「산타 N」의 가장 큰 N. 없으면 0. */
    @Query(value = """
            SELECT COALESCE(MAX(CAST(SUBSTRING(sender_nickname FROM '^산타 ([0-9]+)$') AS INT)), 0)
            FROM letters WHERE map_id = :mapId
            """, nativeQuery = true)
    int maxSantaNumber(Long mapId);
}
