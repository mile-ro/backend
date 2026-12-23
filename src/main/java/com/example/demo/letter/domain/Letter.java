package com.example.demo.letter.domain;

import static com.example.demo.letter.exception.LetterErrorCode.*;

import com.example.demo.letter.exception.LetterException;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "letters")
@SQLRestriction("deleted = false") // 지운 편지는 findById·JPQL 어디서도 안 보인다(편집·열람·지도 모두 404/제외)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Letter {

    private static final int NICKNAME_MAX = 10; // 화면 입력칸과 같게. DB 칸(VARCHAR(20))은 그대로
    private static final int HANMADI_MAX = 100;
    private static final Pattern SIGUNGU_CODE = Pattern.compile("^\\d{5}$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final Pattern SHA256_HEX = Pattern.compile("^[0-9a-f]{64}$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "letter_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private User sender;

    @Column(name = "sender_nickname", nullable = false, length = NICKNAME_MAX)
    private String senderNickname;

    /** 거리 편지만 쓴다. 크리스마스(MAILBOX) 편지는 항상 null. */
    @Column(length = HANMADI_MAX)
    private String hanmadi;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "letter_data")
    private String letterData;

    @Column(name = "character_face_key", columnDefinition = "text")
    private String characterFaceKey;

    @Column(name = "departure_sigungu_code", length = 5)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String departureSigunguCode;

    @Column(name = "share_token_hash", unique = true)
    private String shareTokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LetterStatus status;

    @Column(name = "sealed_at")
    private Instant sealedAt;

    @Column(name = "first_opened_at")
    private Instant firstOpenedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LetterType type = LetterType.DISTANCE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "map_id")
    private MileMap mileMap;

    /** 봉투 모양(평문 JSON): {design, decoration, envelopeImageKey}. 지도 핀에 쓰인다. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column
    private String envelope;

    /** 주인이 숨긴 시각. 값이 있으면 지도와 편지 수에서 빠진다. */
    @Column(name = "hidden_at")
    private Instant hiddenAt;

    /**
     * 관리자가 지운 편지(soft delete). 위 @SQLRestriction이 JPA 조회에서 빼고, 관리자 화면(JDBC)에서만 바꾸고 되돌린다.
     * 엔티티 저장에서는 빼 둔다(insertable·updatable = false, 새 편지는 DB 기본값 false). Letter는 모든 칸을 다시 쓰는 UPDATE라,
     * 편지를 읽은 뒤 관리자가 지우고 그다음 열기(markFirstOpened) 같은 저장이 커밋되면 옛 값 false로 삭제를 되돌려 버린다.
     */
    @Column(nullable = false, insertable = false, updatable = false)
    private boolean deleted;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    private Letter(User sender, String senderNickname, String hanmadi, String letterData,
                   String departureSigunguCode, Instant now) {
        this.sender = sender;
        this.senderNickname = senderNickname;
        this.hanmadi = hanmadi;
        this.letterData = letterData;
        this.departureSigunguCode = departureSigunguCode;
        this.status = LetterStatus.DRAFT;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static Letter create(User sender, String senderNickname, String hanmadi, String letterData,
                                String departureSigunguCode, Instant now) {
        if (sender == null) throw new LetterException(SENDER_REQUIRED);
        if (senderNickname == null || senderNickname.isBlank()) throw new LetterException(NICKNAME_REQUIRED);
        if (senderNickname.length() > NICKNAME_MAX) throw new LetterException(NICKNAME_TOO_LONG);
        if (hanmadi == null || hanmadi.isBlank()) throw new LetterException(HANMADI_REQUIRED);
        if (hanmadi.length() > HANMADI_MAX) throw new LetterException(HANMADI_TOO_LONG);
        if (departureSigunguCode != null && !SIGUNGU_CODE.matcher(departureSigunguCode).matches()) {
            throw new LetterException(INVALID_SIGUNGU_CODE);
        }
        if (now == null) throw new LetterException(CREATED_AT_REQUIRED);
        return new Letter(sender, senderNickname, hanmadi, letterData, departureSigunguCode, now);
    }

    /** 크리스마스 마일맵에 남기는 편지의 초안. 한마디는 없다. */
    public static Letter createMailbox(User sender, String senderNickname, MileMap mileMap,
                                       String envelope, String letterData, Instant now) {
        if (sender == null) throw new LetterException(SENDER_REQUIRED);
        if (senderNickname == null || senderNickname.isBlank()) throw new LetterException(NICKNAME_REQUIRED);
        if (senderNickname.length() > NICKNAME_MAX) throw new LetterException(NICKNAME_TOO_LONG);
        if (mileMap == null) throw new LetterException(MILEMAP_REQUIRED);
        if (now == null) throw new LetterException(CREATED_AT_REQUIRED);
        Letter letter = new Letter(sender, senderNickname, null, letterData, null, now);
        letter.type = LetterType.MAILBOX;
        letter.mileMap = mileMap;
        letter.envelope = envelope;
        return letter;
    }

    /** 닉네임 바꾸기(다시 뽑기 · 직접 입력). 봉인 전에만 바꿀 수 있다. */
    public void changeNickname(String senderNickname, Instant now) {
        if (status == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        if (senderNickname == null || senderNickname.isBlank()) throw new LetterException(NICKNAME_REQUIRED);
        if (senderNickname.length() > NICKNAME_MAX) throw new LetterException(NICKNAME_TOO_LONG);
        if (CONTROL.matcher(senderNickname).find()) throw new LetterException(INVALID_NICKNAME); // 지도 핀에 평문으로 보여서 NUL 같은 제어문자는 받지 않는다
        if (now == null) throw new LetterException(CREATED_AT_REQUIRED);
        this.senderNickname = senderNickname;
        this.updatedAt = now;
    }

    /** 임시 저장. 값이 null인 칸은 그대로 두고, 봉인 전에만 바꿀 수 있다. */
    public void saveDraft(String envelope, String letterData, String departureSigunguCode, Instant now) {
        if (status == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        if (departureSigunguCode != null && !SIGUNGU_CODE.matcher(departureSigunguCode).matches()) {
            throw new LetterException(INVALID_SIGUNGU_CODE);
        }
        if (now == null) throw new LetterException(CREATED_AT_REQUIRED);
        if (envelope != null) this.envelope = envelope;
        if (letterData != null) this.letterData = letterData;
        if (departureSigunguCode != null) this.departureSigunguCode = departureSigunguCode;
        this.updatedAt = now;
    }

    /** 편집 API 공통 오류 순서. */
    public void requireEditableMailbox(Long userId, Instant now) {
        if (!sender.getId().equals(userId)) throw new LetterException(NOT_LETTER_OWNER);
        if (mileMap == null) throw new LetterException(LETTER_NOT_FOUND);
        if (status == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        if (!now.isBefore(mileMap.getOpensAt())) throw new LetterException(MAILBOX_CLOSED);
    }

    public void changeCharacterFace(String key, Instant now) {
        if (status == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        if (now == null) throw new LetterException(CREATED_AT_REQUIRED);
        this.characterFaceKey = key;
        this.updatedAt = now;
    }

    /** 거리 편지 봉인(공유 토큰 해시 필수). MVP에서는 쓰지 않는다. */
    public void sealDistance(String shareTokenHash, Instant now) {
        if (status == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        if (shareTokenHash == null || shareTokenHash.isBlank()) throw new LetterException(SHARE_TOKEN_HASH_REQUIRED);
        if (!SHA256_HEX.matcher(shareTokenHash).matches()) throw new LetterException(INVALID_SHARE_TOKEN_HASH);
        if (now == null) throw new LetterException(SEALED_AT_REQUIRED);
        this.status = LetterStatus.SEALED;
        this.shareTokenHash = shareTokenHash;
        this.sealedAt = now;
        this.updatedAt = now;
    }

    /** 크리스마스 편지 봉인. 공유 토큰은 없다. 본문(letter_data)과 출발 지역은 미리 채워져 있어야 한다. */
    public void sealMailbox(Instant now) {
        if (status == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        if (type != LetterType.MAILBOX) throw new LetterException(NOT_MAILBOX_LETTER);
        if (letterData == null || departureSigunguCode == null) throw new LetterException(MISSING_FIELDS);
        if (now == null) throw new LetterException(SEALED_AT_REQUIRED);
        this.status = LetterStatus.SEALED;
        this.sealedAt = now;
        this.updatedAt = now;
    }

    /** 처음 열린 시각만 남긴다. 이미 있으면 그대로 둔다. */
    public void markFirstOpened(Instant now) {
        if (firstOpenedAt == null) this.firstOpenedAt = now;
    }

    /** 본문 데이터(암호화된 letter_data)를 통째로 바꾼다. 봉인 전에만 가능. */
    public void changeLetterData(String letterData, Instant now) {
        if (status == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        if (now == null) throw new LetterException(CREATED_AT_REQUIRED);
        this.letterData = letterData;
        this.updatedAt = now;
    }
}
