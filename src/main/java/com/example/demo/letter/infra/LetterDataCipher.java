package com.example.demo.letter.infra;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.kms.KmsClient;
import software.amazon.awssdk.services.kms.model.DataKeySpec;
import software.amazon.awssdk.services.kms.model.DecryptRequest;
import software.amazon.awssdk.services.kms.model.GenerateDataKeyRequest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 편지 본문(letter_data)의 봉투 암호화. 편지마다 KMS 데이터 키를 새로 받아 AES-256-GCM으로 잠그고,
 * 저장 모양은 {"v":1,"kid","edk","iv","ct"}(모두 base64 문자열). 평문 데이터 키는 저장하지 않는다.
 * 읽을 때 v가 없는 값은 암호화 도입 전 평문이라 그대로 돌려준다. 쓸 때는 항상 암호화한다.
 */
@Component
public class LetterDataCipher {

    private static final int VERSION = 1;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final KmsClient kms;
    private final ObjectMapper json;
    private final String keyId;
    private final SecureRandom random = new SecureRandom();

    public LetterDataCipher(KmsClient kms, ObjectMapper json, @Value("${app.kms.key-id}") String keyId) {
        this.kms = kms;
        this.json = json;
        this.keyId = keyId;
    }

    public String encrypt(String plainJson) {
        var dataKey = kms.generateDataKey(GenerateDataKeyRequest.builder().keyId(keyId).keySpec(DataKeySpec.AES_256).build());
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        byte[] ct = aes(Cipher.ENCRYPT_MODE, dataKey.plaintext().asByteArray(), iv,
                plainJson.getBytes(StandardCharsets.UTF_8));
        Base64.Encoder b64 = Base64.getEncoder();
        return json.createObjectNode()
                .put("v", VERSION)
                .put("kid", dataKey.keyId()) // alias가 아니라 실제로 쓰인 키(ARN)를 남긴다
                .put("edk", b64.encodeToString(dataKey.ciphertextBlob().asByteArray()))
                .put("iv", b64.encodeToString(iv))
                .put("ct", b64.encodeToString(ct))
                .toString();
    }

    public String decrypt(String stored) {
        JsonNode node = json.readTree(stored);
        if (!node.has("v")) return stored; // 암호화 도입 전 평문
        if (!node.get("v").isInt() || node.get("v").asInt() != VERSION) {
            throw new IllegalStateException("지원하지 않는 letter_data 버전: " + node.get("v"));
        }
        for (String field : new String[] {"kid", "edk", "iv", "ct"}) {
            if (!node.hasNonNull(field) || !node.get(field).isString() || node.get(field).asString().isBlank()) {
                throw new IllegalStateException("letter_data 형식이 올바르지 않습니다: " + field + " 없음");
            }
        }
        Base64.Decoder b64 = Base64.getDecoder();
        byte[] edk;
        byte[] iv;
        byte[] ct;
        try {
            edk = b64.decode(node.get("edk").asString());
            iv = b64.decode(node.get("iv").asString());
            ct = b64.decode(node.get("ct").asString());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("letter_data 형식이 올바르지 않습니다: base64가 아님", e);
        }
        if (iv.length != IV_BYTES) {
            throw new IllegalStateException("letter_data 형식이 올바르지 않습니다: iv는 " + IV_BYTES + "바이트여야 함");
        }
        byte[] key = kms.decrypt(DecryptRequest.builder()
                        .keyId(node.get("kid").asString())
                        .ciphertextBlob(SdkBytes.fromByteArray(edk))
                        .build())
                .plaintext().asByteArray();
        return new String(aes(Cipher.DECRYPT_MODE, key, iv, ct), StandardCharsets.UTF_8);
    }

    private static byte[] aes(int mode, byte[] key, byte[] iv, byte[] input) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("letter_data 암복호화 실패", e); // 변조·키 불일치. 내용은 로그에 남기지 않는다
        }
    }
}
