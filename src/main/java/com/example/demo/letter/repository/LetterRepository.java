package com.example.demo.letter.repository;

import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface LetterRepository extends JpaRepository<Letter, Long> {

    /** 쓰던 초안 재사용용. */
    Optional<Letter> findFirstBySenderIdAndMileMapIdAndStatusOrderByIdDesc(Long senderId, Long mapId, LetterStatus status);

    /** 한 사람은 한 마일맵에 한 통만 봉인한다. */
    boolean existsBySenderIdAndMileMapIdAndStatus(Long senderId, Long mapId, LetterStatus status);

    /** 같은 마일맵에서 이미 쓰인 닉네임 전부(숨김·봉인 포함). 새 닉네임을 겹치지 않게 뽑는 데 쓴다. */
    @Query("select l.senderNickname from Letter l where l.mileMap.id = :mapId")
    List<String> findNicknamesByMapId(Long mapId);

    /** 마일맵 보기의 「센 편지」: 봉인됐고 숨기지 않은 편지. 핀 순서는 봉인한 순서. */
    List<Letter> findByMileMap_IdAndStatusAndHiddenAtIsNullOrderBySealedAtAscIdAsc(Long mapId, LetterStatus status);

    /**
     * 마일맵 보기 캐시가 「그대로인가」 확인하는 값. 엔티티를 만들지 않는 집계 한 번이다.
     * markFirstOpened는 updated_at을 바꾸지 않아서 열린 편지 수를 따로 센다.
     */
    @Query("select new com.example.demo.letter.repository.MapStamp(count(l), max(l.updatedAt), count(l.firstOpenedAt)) "
            + "from Letter l where l.mileMap.id = :mapId and l.status = :status and l.hiddenAt is null")
    MapStamp stampOf(Long mapId, LetterStatus status);

    /** 편지를 한 통이라도 봉인한 사람 수(중복 제거). 주인이 나중에 숨긴 편지도 쓴 것은 맞으므로 센다. 관리자가 지운 편지는 @SQLRestriction으로 빠진다. */
    @Query("select count(distinct l.sender.id) from Letter l "
            + "where l.status = com.example.demo.letter.domain.LetterStatus.SEALED")
    long countSealedWriters();

    /** 읽고 고쳐 쓰는 작업(letter_data 병합 등)용. 같은 편지에 동시에 쓰면 뒤 요청이 앞 요청이 끝나길 기다린다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Letter l where l.id = :id")
    Optional<Letter> findByIdForUpdate(Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select l from Letter l where l.id = :id")
    Optional<Letter> findByIdForShare(Long id);
}
