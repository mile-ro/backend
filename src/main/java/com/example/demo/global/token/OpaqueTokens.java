package com.example.demo.global.token;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 세션 쿠키·메일 링크에 쓰는 추측 불가능한 토큰.
 * 원문은 사용자에게만 주고, DB에는 SHA-256 해시(64자리 hex)만 저장한다.
 * DB가 유출돼도 해시로는 쿠키를 만들 수 없다.
 */
public final class OpaqueTokens {

    private static final int TOKEN_BYTES = 32; // 256비트
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private OpaqueTokens() {
    }

    /** URL·쿠키에 그대로 넣을 수 있는 base64url 문자열 (43자). */
    public static String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return URL_ENCODER.encodeToString(bytes);
    }

    /** 엔티티가 검사하는 형식(소문자 64자리 hex)에 맞춘 SHA-256 해시. */
    public static String hash(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("해시할 토큰이 비어 있습니다.");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 쓸 수 없는 JVM입니다.", e);
        }
    }
}
