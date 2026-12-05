package com.example.demo.letter.repository;

import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LetterRepository extends JpaRepository<Letter, Long> {

    /** 쓰던 초안 재사용용. */
    Optional<Letter> findFirstBySenderIdAndMileMapIdAndStatusOrderByIdDesc(Long senderId, Long mapId, LetterStatus status);

    /** 같은 마일맵에서 이미 쓰인 닉네임 전부(숨김·봉인 포함). 새 닉네임을 겹치지 않게 뽑는 데 쓴다. */
    @Query("select l.senderNickname from Letter l where l.mileMap.id = :mapId")
    List<String> findNicknamesByMapId(Long mapId);

    /** 마일맵 보기의 「센 편지」: 봉인됐고 숨기지 않은 편지. 핀 순서는 봉인한 순서. */
    List<Letter> findByMileMap_IdAndStatusAndHiddenAtIsNullOrderBySealedAtAscIdAsc(Long mapId, LetterStatus status);
}
