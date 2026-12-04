package com.example.demo.letter.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.kms.KmsClient;
import software.amazon.awssdk.services.kms.model.DecryptRequest;
import software.amazon.awssdk.services.kms.model.DecryptResponse;
import software.amazon.awssdk.services.kms.model.GenerateDataKeyRequest;
import software.amazon.awssdk.services.kms.model.GenerateDataKeyResponse;
import tools.jackson.databind.json.JsonMapper;

/** KMS는 가짜로 바꿔 끼운다: 데이터 키를 뒤집은 값을 edk로 쓴다. 실제 KMS 호출은 배포 후 스모크로 본다. */
class LetterDataCipherTest {

    private static final String KEY_ID = "alias/test-key";
    private static final String KEY_ARN = "arn:aws:kms:ap-northeast-2:111122223333:key/test-key-id";
    private final JsonMapper json = JsonMapper.builder().build();
    private LetterDataCipher cipher;
    private KmsClient kms;

    @BeforeEach
    void setUp() {
        kms = mock(KmsClient.class);
        when(kms.generateDataKey(any(GenerateDataKeyRequest.class))).thenAnswer(inv -> {
            byte[] key = new byte[32];
            new SecureRandom().nextBytes(key);
            return GenerateDataKeyResponse.builder()
                    .plaintext(SdkBytes.fromByteArray(key))
                    .ciphertextBlob(SdkBytes.fromByteArray(reversed(key)))
                    .keyId(KEY_ARN)
                    .build();
        });
        when(kms.decrypt(any(DecryptRequest.class))).thenAnswer(inv -> {
            DecryptRequest req = inv.getArgument(0);
            return DecryptResponse.builder()
                    .plaintext(SdkBytes.fromByteArray(reversed(req.ciphertextBlob().asByteArray())))
                    .build();
        });
        cipher = new LetterDataCipher(kms, json, KEY_ID);
    }

    private static byte[] reversed(byte[] a) {
        byte[] r = new byte[a.length];
        for (int i = 0; i < a.length; i++) r[i] = a[a.length - 1 - i];
        return r;
    }

    @Test
    void 암호화한_값은_약속한_모양이고_평문이_보이지_않는다() {
        String stored = cipher.encrypt("{\"content\":\"혜지야 메리 크리스마스!\"}");

        var node = json.readTree(stored);
        assertThat(node.get("v").asInt()).isEqualTo(1);
        assertThat(node.get("kid").asString()).isEqualTo(KEY_ARN); // 설정한 alias가 아니라 KMS가 알려 준 실제 키
        assertThat(node.propertyNames()).containsExactlyInAnyOrder("v", "kid", "edk", "iv", "ct");
        assertThat(Base64.getDecoder().decode(node.get("iv").asString())).hasSize(12);
        assertThat(stored).doesNotContain("혜지야").doesNotContain("content");
    }

    @Test
    void 데이터_키는_AES_256으로_요청하고_태그는_16바이트다() {
        String plain = "{\"content\":\"abc\"}";

        String stored = cipher.encrypt(plain);

        var captor = org.mockito.ArgumentCaptor.forClass(GenerateDataKeyRequest.class);
        org.mockito.Mockito.verify(kms).generateDataKey(captor.capture());
        assertThat(captor.getValue().keySpecAsString()).isEqualTo("AES_256");
        assertThat(captor.getValue().keyId()).isEqualTo(KEY_ID);
        byte[] ct = Base64.getDecoder().decode(json.readTree(stored).get("ct").asString());
        assertThat(ct).hasSize(plain.getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 16); // GCM 태그 128비트
    }

    @Test
    void 암호화했다가_풀면_원래_값이다() {
        String plain = "{\"content\":\"혜지야 메리 크리스마스!\"}";

        assertThat(cipher.decrypt(cipher.encrypt(plain))).isEqualTo(plain);
    }

    @Test
    void 같은_본문도_매번_다른_값으로_저장된다() {
        String plain = "{\"content\":\"같은 글\"}";

        var a = json.readTree(cipher.encrypt(plain));
        var b = json.readTree(cipher.encrypt(plain));

        assertThat(a.get("iv").asString()).isNotEqualTo(b.get("iv").asString());
        assertThat(a.get("edk").asString()).isNotEqualTo(b.get("edk").asString());
        assertThat(a.get("ct").asString()).isNotEqualTo(b.get("ct").asString());
    }

    @Test
    void 암호문이_바뀌면_풀지_못한다() {
        var node = (tools.jackson.databind.node.ObjectNode) json.readTree(cipher.encrypt("{\"content\":\"글\"}"));
        byte[] ct = Base64.getDecoder().decode(node.get("ct").asString());
        ct[0] ^= 1;
        node.put("ct", Base64.getEncoder().encodeToString(ct));

        assertThatThrownBy(() -> cipher.decrypt(node.toString())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 지원하지_않는_v나_숫자가_아닌_v는_거절한다() {
        assertThatThrownBy(() -> cipher.decrypt("{\"v\":2,\"kid\":\"k\",\"edk\":\"AA==\",\"iv\":\"AA==\",\"ct\":\"AA==\"}"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("버전");
        assertThatThrownBy(() -> cipher.decrypt("{\"v\":\"1\",\"kid\":\"k\",\"edk\":\"AA==\",\"iv\":\"AA==\",\"ct\":\"AA==\"}"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("버전");
    }

    @Test
    void 필수_필드가_빠졌거나_비었으면_무슨_필드인지_알려_주며_거절한다() {
        for (String field : new String[] {"kid", "edk", "iv", "ct"}) {
            var node = (tools.jackson.databind.node.ObjectNode) json.readTree(cipher.encrypt("{\"content\":\"글\"}"));
            node.remove(field);
            assertThatThrownBy(() -> cipher.decrypt(node.toString()))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining(field);
        }
        var blank = (tools.jackson.databind.node.ObjectNode) json.readTree(cipher.encrypt("{\"content\":\"글\"}"));
        blank.put("ct", " ");
        assertThatThrownBy(() -> cipher.decrypt(blank.toString()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ct");
    }

    @Test
    void base64가_아니거나_iv_길이가_다르면_거절한다() {
        var bad64 = (tools.jackson.databind.node.ObjectNode) json.readTree(cipher.encrypt("{\"content\":\"글\"}"));
        bad64.put("edk", "!!!not-base64!!!");
        assertThatThrownBy(() -> cipher.decrypt(bad64.toString()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("base64");

        var shortIv = (tools.jackson.databind.node.ObjectNode) json.readTree(cipher.encrypt("{\"content\":\"글\"}"));
        shortIv.put("iv", Base64.getEncoder().encodeToString(new byte[8]));
        assertThatThrownBy(() -> cipher.decrypt(shortIv.toString()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("iv");
    }

    @Test
    void v가_없는_옛_평문은_그대로_돌려준다() {
        String legacy = "{\"content\":\"옛 편지\"}";

        assertThat(cipher.decrypt(legacy)).isEqualTo(legacy);
    }
}
