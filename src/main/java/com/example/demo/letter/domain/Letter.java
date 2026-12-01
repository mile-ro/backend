package com.example.demo.letter.domain;

import static com.example.demo.letter.exception.LetterErrorCode.*;

import com.example.demo.letter.exception.LetterException;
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
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "letters")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Letter {

    private static final int NICKNAME_MAX = 20;
    private static final int HANMADI_MAX = 100;
    private static final Pattern SIGUNGU_CODE = Pattern.compile("^\\d{5}$");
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

    @Column(nullable = false, length = HANMADI_MAX)
    private String hanmadi;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "letter_data")
    private String letterData;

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

    public void seal(String shareTokenHash, Instant now) {
        if (status == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        if (shareTokenHash == null || shareTokenHash.isBlank()) throw new LetterException(SHARE_TOKEN_HASH_REQUIRED);
        if (!SHA256_HEX.matcher(shareTokenHash).matches()) throw new LetterException(INVALID_SHARE_TOKEN_HASH);
        if (now == null) throw new LetterException(SEALED_AT_REQUIRED);
        this.status = LetterStatus.SEALED;
        this.shareTokenHash = shareTokenHash;
        this.sealedAt = now;
        this.updatedAt = now;
    }
}
