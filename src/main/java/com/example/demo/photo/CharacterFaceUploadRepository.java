package com.example.demo.photo;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface CharacterFaceUploadRepository extends JpaRepository<CharacterFaceUpload, String> {

    interface CleanupCandidate {
        String getUploadKey();
        Long getLetterId();
    }

    @Query("""
            select u.uploadKey as uploadKey, u.letterId as letterId
            from CharacterFaceUpload u
            where u.uploadKey > :afterKey and (u.stagingUntil <= :now or u.deleteAfter <= :now)
            order by u.uploadKey
            """)
    List<CleanupCandidate> findDue(Instant now, String afterKey, Pageable page);
}
