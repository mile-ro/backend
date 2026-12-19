package com.example.demo.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.exception.ErrorCode;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.exception.LetterErrorCode;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** 내 편지·봉인 전 판정과 사진 삭제를 실제 DB에서 확인한다. S3와 암호화기는 가짜로 바꿔 호출만 본다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, PhotoService.class, PhotoServiceDbTest.Json.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PhotoServiceDbTest {

    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");
    private static final String KEY = "letters/%d/photo/0b8f3c1e-0000-4000-8000-000000000001.png";
    private static final String STORED = "{\"v\":1,\"kid\":\"k\",\"edk\":\"e\",\"iv\":\"i\",\"ct\":\"OLD\"}";

    @TestConfiguration
    static class Json {
        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }
    }

    @Autowired PhotoService service;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired LetterRepository letters;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @MockitoBean Clock clock;
    @MockitoBean LetterDataCipher cipher;
    @MockitoBean CharacterFaces characterFaces;
    @MockitoBean PhotoStorage storage;

    private Long owner;
    private Long friend;
    private Long letterId;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW);
        when(cipher.encrypt(anyString())).thenReturn("{\"v\":1,\"kid\":\"k\",\"edk\":\"e\",\"iv\":\"i\",\"ct\":\"NEW\"}");
        User ownerUser = users.save(User.create(null, null, NOW));
        User friendUser = users.save(User.create(null, null, NOW));
        owner = ownerUser.getId();
        friend = friendUser.getId();
        MileMap map = mileMaps.save(MileMap.create(ownerUser, MileMapKind.PERSONAL, "혜지", "11440",
                "a".repeat(64), Instant.parse("2026-12-24T15:00:00Z"), NOW));
        letterId = letters.save(Letter.createMailbox(friendUser, "커비", map, null, null, NOW)).getId();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    private void storeData(String plain) {
        jdbc.update("UPDATE letters SET letter_data = ?::jsonb WHERE letter_id = ?", STORED, letterId);
        when(cipher.decrypt(anyString())).thenReturn(plain); // DB가 jsonb를 다시 써서 저장 문자열이 달라지므로 값은 가리지 않는다
    }

    private String letterData() {
        return jdbc.queryForObject("SELECT letter_data::text FROM letters WHERE letter_id = ?", String.class, letterId);
    }

    // ---- 업로드 주소 ----

    @Test
    void 내_편지면_저장소에_발급을_맡기고_결과를_그대로_돌려준다() {
        var issued = new PhotoStorage.UploadUrl("letters/1/photo/a.png", "https://s3/x");
        when(storage.issueUploadUrl(letterId, "LETTER_PHOTO", "image/png", 1000)).thenReturn(issued);

        assertThat(service.issueUploadUrl(friend, letterId, "LETTER_PHOTO", "image/png", 1000)).isEqualTo(issued);
    }

    @Test
    void 남의_편지_없는_편지_봉인된_편지에는_발급하지_않는다() {
        assertCode(() -> service.issueUploadUrl(owner, letterId, "LETTER_PHOTO", "image/png", 1), LetterErrorCode.NOT_LETTER_OWNER);
        assertCode(() -> service.issueUploadUrl(friend, letterId + 999, "LETTER_PHOTO", "image/png", 1), LetterErrorCode.LETTER_NOT_FOUND);
        jdbc.update("UPDATE letters SET status = 'SEALED', sealed_at = now() WHERE letter_id = ?", letterId);
        assertCode(() -> service.issueUploadUrl(friend, letterId, "LETTER_PHOTO", "image/png", 1), LetterErrorCode.ALREADY_SEALED);
        org.mockito.Mockito.verifyNoInteractions(storage);
    }

    @Test
    void 열리는_시각이_지나면_발급도_삭제도_MAILBOX_CLOSED이고_봉인이_먼저다() {
        storeData("{\"photoKey\":\"" + KEY.formatted(letterId) + "\"}");
        var opens = Instant.parse("2026-12-24T15:00:00Z");

        when(clock.instant()).thenReturn(opens.minusSeconds(1));
        service.issueUploadUrl(friend, letterId, "LETTER_PHOTO", "image/png", 1); // 마지막 순간까지는 된다
        when(clock.instant()).thenReturn(opens);
        assertCode(() -> service.issueUploadUrl(friend, letterId, "LETTER_PHOTO", "image/png", 1), LetterErrorCode.MAILBOX_CLOSED);
        assertCode(() -> service.deletePhoto(friend, letterId), LetterErrorCode.MAILBOX_CLOSED);
        assertCode(() -> service.deletePhoto(owner, letterId), LetterErrorCode.NOT_LETTER_OWNER); // 남의 편지는 닫힘보다 먼저 거절
        jdbc.update("UPDATE letters SET status = 'SEALED', sealed_at = now() WHERE letter_id = ?", letterId);
        assertCode(() -> service.deletePhoto(friend, letterId), LetterErrorCode.ALREADY_SEALED);
        verify(storage, never()).delete(anyString());
    }

    @Test
    void 마일맵이_없는_1대1_편지는_닫힘_검사에서_NPE_없이_지나간다() {
        User sender = users.findById(friend).orElseThrow();
        Long id = letters.save(Letter.create(sender, "혜지", "한마디", null, null, NOW)).getId();
        when(clock.instant()).thenReturn(Instant.parse("2027-01-01T00:00:00Z"));

        service.issueUploadUrl(friend, id, "LETTER_PHOTO", "image/png", 1);
        service.deletePhoto(friend, id);
    }

    // ---- 삭제 ----

    @Test
    void 삭제하면_S3에서_지우고_사진_칸만_비운_채_다시_암호화한다() {
        String key = KEY.formatted(letterId);
        storeData("{\"content\":\"본문\",\"photoKey\":\"" + key + "\",\"photoLayout\":{\"x\":1,\"y\":2,\"scale\":1}}");

        service.deletePhoto(friend, letterId);

        verify(storage).delete(key);
        ArgumentCaptor<String> plain = ArgumentCaptor.forClass(String.class);
        verify(cipher).encrypt(plain.capture());
        assertThat(json.readTree(plain.getValue()).get("content").asString()).isEqualTo("본문");
        assertThat(plain.getValue()).doesNotContain("photoKey").doesNotContain("photoLayout");
        assertThat(letterData()).contains("NEW");
    }

    @Test
    void 다른_편지의_key가_저장돼_있으면_칸만_비우고_S3_객체는_지우지_않는다() {
        for (String foreign : new String[] {"letters/%d/photo/0b8f3c1e-0000-4000-8000-000000000001.png".formatted(letterId + 1),
                "garbage", "letters/%d/envelope/0b8f3c1e-0000-4000-8000-000000000001.png".formatted(letterId)}) {
            storeData("{\"content\":\"본문\",\"photoKey\":\"" + foreign + "\"}");

            service.deletePhoto(friend, letterId);

            verify(storage, never()).delete(anyString());
        }
    }

    @Test
    void 복호화한_값이_객체가_아니어도_500이_아니라_아무_일도_하지_않는다() {
        for (String weird : new String[] {"[1]", "\"x\"", "null", "5"}) {
            storeData(weird);

            service.deletePhoto(friend, letterId);
        }
        verify(storage, never()).delete(anyString());
        verify(cipher, never()).encrypt(anyString());
    }

    @Test
    void 사진이_없으면_아무_일도_하지_않는다() {
        service.deletePhoto(friend, letterId); // letter_data 없음
        storeData("{\"content\":\"본문\"}");
        service.deletePhoto(friend, letterId); // 사진 칸 없음

        verify(storage, never()).delete(anyString());
        verify(cipher, never()).encrypt(anyString());
        assertThat(letterData()).contains("OLD");
    }

    @Test
    void S3_삭제가_실패하면_DB도_되돌아가_key가_남는다() {
        String key = KEY.formatted(letterId);
        storeData("{\"photoKey\":\"" + key + "\"}");
        org.mockito.Mockito.doThrow(new IllegalStateException("s3 down")).when(storage).delete(key);

        assertThatThrownBy(() -> service.deletePhoto(friend, letterId)).isInstanceOf(IllegalStateException.class);

        assertThat(letterData()).contains("OLD");
    }

    @Test
    void 삭제도_남의_편지_없는_편지_봉인된_편지는_거절한다() {
        storeData("{\"photoKey\":\"" + KEY.formatted(letterId) + "\"}");

        assertCode(() -> service.deletePhoto(owner, letterId), LetterErrorCode.NOT_LETTER_OWNER);
        assertCode(() -> service.deletePhoto(friend, letterId + 999), LetterErrorCode.LETTER_NOT_FOUND);
        jdbc.update("UPDATE letters SET status = 'SEALED', sealed_at = now() WHERE letter_id = ?", letterId);
        assertCode(() -> service.deletePhoto(friend, letterId), LetterErrorCode.ALREADY_SEALED);
        verify(storage, never()).delete(anyString());
    }

    private static void assertCode(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
