package com.example.demo.milemap.domain;

import static com.example.demo.milemap.exception.MileMapErrorCode.*;

import com.example.demo.milemap.exception.MileMapException;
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
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 마일맵. 상태(COLLECTING 등)는 저장하지 않고 시각과 편지로 계산한다. */
@Entity
@Table(name = "maps")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MileMap {

    private static final int NAME_MAX = 20;
    private static final Pattern SIGUNGU_CODE = Pattern.compile("^\\d{5}$");
    private static final Pattern SHA256_HEX = Pattern.compile("^[0-9a-f]{64}$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "map_id")
    private Long id;

    /** API의 milemapId. 내부 id는 밖으로 내보내지 않는다. */
    @Column(name = "public_id", nullable = false, unique = true, updatable = false)
    private UUID publicId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_user_id", nullable = false)
    private User owner;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MileMapKind kind;

    @Column(nullable = false, length = NAME_MAX)
    private String name;

    @Column(name = "home_sigungu_code", nullable = false, length = 5)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String homeSigunguCode;

    @Column(name = "manage_token_hash", nullable = false, unique = true, length = 64)
    private String manageTokenHash;

    @Column(name = "opens_at", nullable = false)
    private Instant opensAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    private MileMap(User owner, MileMapKind kind, String name, String homeSigunguCode,
                    String manageTokenHash, Instant opensAt, Instant createdAt) {
        this.publicId = UUID.randomUUID();
        this.owner = owner;
        this.kind = kind;
        this.name = name;
        this.homeSigunguCode = homeSigunguCode;
        this.manageTokenHash = manageTokenHash;
        this.opensAt = opensAt;
        this.createdAt = createdAt;
    }

    public static MileMap create(User owner, MileMapKind kind, String name, String homeSigunguCode,
                                 String manageTokenHash, Instant opensAt, Instant now) {
        if (owner == null) throw new MileMapException(OWNER_REQUIRED);
        if (kind == null) throw new MileMapException(KIND_REQUIRED);
        if (name == null || name.isBlank()) throw new MileMapException(NAME_REQUIRED);
        if (name.length() > NAME_MAX) throw new MileMapException(NAME_TOO_LONG);
        if (homeSigunguCode == null || !SIGUNGU_CODE.matcher(homeSigunguCode).matches()) {
            throw new MileMapException(INVALID_SIGUNGU_CODE);
        }
        if (manageTokenHash == null || !SHA256_HEX.matcher(manageTokenHash).matches()) {
            throw new MileMapException(INVALID_MANAGE_TOKEN_HASH);
        }
        if (opensAt == null) throw new MileMapException(OPENS_AT_REQUIRED);
        if (now == null) throw new MileMapException(CREATED_AT_REQUIRED);
        return new MileMap(owner, kind, name, homeSigunguCode, manageTokenHash, opensAt, now);
    }

    /** 관리 링크를 새로 받을 때. 해시를 덮어써서 옛 링크는 바로 못 쓰게 된다. */
    public void changeManageTokenHash(String manageTokenHash) {
        if (manageTokenHash == null || !SHA256_HEX.matcher(manageTokenHash).matches()) {
            throw new MileMapException(INVALID_MANAGE_TOKEN_HASH);
        }
        this.manageTokenHash = manageTokenHash;
    }
}
