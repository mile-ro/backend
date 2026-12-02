package com.example.demo.global.token;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OpaqueTokensTest {

    @Test
    void 토큰은_URL에_그대로_넣을_수_있는_43자_base64url이다() {
        String token = OpaqueTokens.generate();

        assertThat(token).hasSize(43).matches("^[A-Za-z0-9_-]+$");
    }

    @Test
    void 토큰은_매번_다르다() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            tokens.add(OpaqueTokens.generate());
        }

        assertThat(tokens).hasSize(1_000);
    }

    @Test
    void 해시는_엔티티가_요구하는_소문자_64자리_hex다() {
        String hash = OpaqueTokens.hash(OpaqueTokens.generate());

        assertThat(hash).matches("^[0-9a-f]{64}$");
    }

    @Test
    void 같은_토큰은_항상_같은_해시가_나온다() {
        // SHA-256("abc")의 표준 테스트 벡터
        assertThat(OpaqueTokens.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void 빈_토큰은_해시할_수_없다() {
        assertThatThrownBy(() -> OpaqueTokens.hash(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OpaqueTokens.hash(" ")).isInstanceOf(IllegalArgumentException.class);
    }
}
