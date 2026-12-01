package com.example.demo.session.domain;

import static com.example.demo.session.exception.SessionErrorCode.*;

import com.example.demo.session.exception.SessionException;
import com.example.demo.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Session {

    private static final Pattern SHA256_HEX = Pattern.compile("^[0-9a-f]{64}$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "session_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "token_hash", nullable = false, unique = true)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    private Session(User user, String tokenHash, Instant expiresAt, Instant createdAt) {
        this.user = user;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    /** 만료 시각은 호출하는 쪽이 정한다(기간 정책을 엔티티가 모른다). */
    public static Session create(User user, String tokenHash, Instant expiresAt, Instant now) {
        if (user == null) throw new SessionException(USER_REQUIRED);
        if (tokenHash == null || tokenHash.isBlank()) throw new SessionException(TOKEN_HASH_REQUIRED);
        if (!SHA256_HEX.matcher(tokenHash).matches()) throw new SessionException(INVALID_TOKEN_HASH);
        if (expiresAt == null) throw new SessionException(EXPIRES_AT_REQUIRED);
        if (now == null) throw new SessionException(CREATED_AT_REQUIRED);
        if (!expiresAt.isAfter(now)) throw new SessionException(EXPIRES_BEFORE_CREATED);
        return new Session(user, tokenHash, expiresAt, now);
    }

    public void revoke(Instant now) {
        if (revokedAt != null) throw new SessionException(ALREADY_REVOKED);
        if (now == null) throw new SessionException(REVOKED_AT_REQUIRED);
        this.revokedAt = now;
    }

    /** 강제 종료되지 않았고, now가 만료 시각보다 이전이면 유효. 만료 시각 정각부터 무효. */
    public boolean isActive(Instant now) {
        if (now == null) throw new SessionException(CHECKED_AT_REQUIRED);
        return revokedAt == null && now.isBefore(expiresAt);
    }
}
