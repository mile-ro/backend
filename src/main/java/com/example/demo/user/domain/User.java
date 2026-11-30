package com.example.demo.user.domain;

import static com.example.demo.user.exception.UserErrorCode.CREATED_AT_REQUIRED;
import static com.example.demo.user.exception.UserErrorCode.INVALID_EMAIL;
import static com.example.demo.user.exception.UserErrorCode.INVALID_KAKAO_ID;

import com.example.demo.user.exception.UserException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_id")
    private Long id;

    @Column(unique = true)
    private String email;

    @Column(name = "kakao_id", unique = true)
    private Long kakaoId;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    private User(String email, Long kakaoId, Instant createdAt) {
        this.email = email;
        this.kakaoId = kakaoId;
        this.createdAt = createdAt;
    }

    /** email·kakaoId 둘 다 null이면 익명 사용자. */
    public static User create(String email, Long kakaoId, Instant now) {
        if (email != null && !EMAIL.matcher(email).matches()) {
            throw new UserException(INVALID_EMAIL);
        }
        if (kakaoId != null && kakaoId <= 0) {
            throw new UserException(INVALID_KAKAO_ID);
        }
        if (now == null) {
            throw new UserException(CREATED_AT_REQUIRED);
        }
        return new User(email, kakaoId, now);
    }
}
