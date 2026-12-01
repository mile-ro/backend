package com.example.demo.emailverification.domain;

import static com.example.demo.emailverification.exception.EmailVerificationErrorCode.*;

import com.example.demo.emailverification.exception.EmailVerificationException;
import com.example.demo.global.validation.Emails;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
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

@Entity
@Table(name = "email_verifications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EmailVerification {

    private static final Pattern SHA256_HEX = Pattern.compile("^[0-9a-f]{64}$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "verification_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String email;

    @Column(name = "token_hash", nullable = false, unique = true)
    private String tokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VerificationPurpose purpose;

    // ERD는 NULL 허용이지만, 인증 도중 편지가 사라지는 일을 막기 위해 필수로 한다.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "letter_id", nullable = false)
    private Letter letter;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    private EmailVerification(User user, String email, String tokenHash, VerificationPurpose purpose,
                              Letter letter, Instant expiresAt, Instant createdAt) {
        this.user = user;
        this.email = email;
        this.tokenHash = tokenHash;
        this.purpose = purpose;
        this.letter = letter;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    /** 만료 시각은 호출하는 쪽이 정한다. DRAFT·SEAL은 봉인 전 편지, ARCHIVE는 봉인된 편지만 대상이 된다. */
    public static EmailVerification create(User user, String email, String tokenHash, VerificationPurpose purpose,
                                           Letter letter, Instant expiresAt, Instant now) {
        if (user == null) throw new EmailVerificationException(USER_REQUIRED);
        if (email == null || email.isBlank()) throw new EmailVerificationException(EMAIL_REQUIRED);
        if (!Emails.isValid(email)) throw new EmailVerificationException(INVALID_EMAIL);
        if (tokenHash == null || tokenHash.isBlank()) throw new EmailVerificationException(TOKEN_HASH_REQUIRED);
        if (!SHA256_HEX.matcher(tokenHash).matches()) throw new EmailVerificationException(INVALID_TOKEN_HASH);
        if (purpose == null) throw new EmailVerificationException(PURPOSE_REQUIRED);
        if (letter == null) throw new EmailVerificationException(LETTER_REQUIRED);
        validateLetterStatus(purpose, letter);
        if (expiresAt == null) throw new EmailVerificationException(EXPIRES_AT_REQUIRED);
        if (now == null) throw new EmailVerificationException(CREATED_AT_REQUIRED);
        if (!expiresAt.isAfter(now)) throw new EmailVerificationException(EXPIRES_BEFORE_CREATED);
        return new EmailVerification(user, email, tokenHash, purpose, letter, expiresAt, now);
    }

    private static void validateLetterStatus(VerificationPurpose purpose, Letter letter) {
        boolean sealed = letter.getStatus() == LetterStatus.SEALED;
        if (purpose == VerificationPurpose.ARCHIVE && !sealed) throw new EmailVerificationException(LETTER_NOT_SEALED);
        if (purpose != VerificationPurpose.ARCHIVE && sealed) throw new EmailVerificationException(LETTER_NOT_DRAFT);
    }

    public void markUsed(Instant now) {
        if (now == null) throw new EmailVerificationException(USED_AT_REQUIRED);
        if (usedAt != null) throw new EmailVerificationException(ALREADY_USED);
        if (!now.isBefore(expiresAt)) throw new EmailVerificationException(EXPIRED);
        this.usedAt = now;
    }

    /** 미사용이고 now가 만료 시각보다 이전이면 사용 가능. 만료 시각 정각부터 불가. */
    public boolean isUsable(Instant now) {
        if (now == null) throw new EmailVerificationException(CHECKED_AT_REQUIRED);
        return usedAt == null && now.isBefore(expiresAt);
    }
}
