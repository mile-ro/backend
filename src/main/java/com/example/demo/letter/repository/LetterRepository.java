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

    /**
     * 「한 사람 한 통」 판정을 사람·마일맵마다 줄 세운다(트랜잭션이 끝날 때 풀린다). 봉인과 관리자 되돌리기가 같이 쓴다.
     * 서로 다른 편지 행을 바꾸는 두 요청이 「아직 보낸 편지 없음」을 동시에 보고 둘 다 통과하는 걸 막는다.
     * 고유 인덱스로 막지 않는 이유: 규칙 전에 이미 두 통 보낸 사람이 있으면 마이그레이션이 실패한다.
     */
    @Query(value = "select 1 from (select pg_advisory_xact_lock(hashtextextended('one-letter:' || :senderId || ':' || :mapId, 0))) x",
            nativeQuery = true)
    int lockOneLetter(Long senderId, Long mapId);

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

    /** findByIdForUpdate와 같지만 관리자가 지운 편지도 찾는다(native라 @SQLRestriction이 안 걸린다). 내부 정리 작업용. */
    @Query(value = "select * from letters where letter_id = :id for update", nativeQuery = true)
    Optional<Letter> findByIdIncludingDeletedForUpdate(Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select l from Letter l where l.id = :id")
    Optional<Letter> findByIdForShare(Long id);
}
