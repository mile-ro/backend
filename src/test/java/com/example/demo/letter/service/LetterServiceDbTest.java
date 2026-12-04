package com.example.demo.letter.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.exception.BusinessException;
import com.example.demo.global.exception.ErrorCode;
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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 실제 Postgres에서 초안 생성·재사용·산타 번호·닉네임 다시 뽑기와 에러 규칙을 확인한다.
 * 서비스의 트랜잭션이 실제로 커밋되도록 테스트 트랜잭션은 끄고, 저장된 행은 SQL로 직접 읽는다.
 * 암호화기는 가짜로 바꿔 「평문 본문이 암호화기를 거쳐 DB에 들어간다」만 본다(암호화 자체는 LetterDataCipherTest).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, LetterService.class, LetterServiceDbTest.Json.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LetterServiceDbTest {

    private static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z");

    @TestConfiguration
    static class Json {
        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }
    }

    @Autowired LetterService service;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean Clock clock;
    @MockitoBean LetterDataCipher cipher;
    @MockitoSpyBean LetterRepository letters;

    private Long owner;
    private Long friend;
    private String mapId;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW);
        when(cipher.encrypt(anyString())).thenReturn("{\"v\":1,\"kid\":\"k\",\"edk\":\"e\",\"iv\":\"i\",\"ct\":\"ENC\"}");
        User ownerUser = users.save(User.create(null, null, NOW));
        owner = ownerUser.getId();
        friend = users.save(User.create(null, null, NOW)).getId();
        MileMap map = mileMaps.save(MileMap.create(ownerUser, MileMapKind.PERSONAL, "혜지", "11440",
                "a".repeat(64), OPENS_AT, NOW));
        mapId = map.getPublicId().toString();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void 새_초안은_산타_1이고_본문은_암호화되어_저장된다() {
        LetterService.Draft draft = service.createDraft(friend, mapId, "SOCK", null, "혜지야 안녕");

        assertThat(draft.created()).isTrue();
        assertThat(draft.senderNickname()).isEqualTo("산타 1");
        verify(cipher).encrypt(contains("혜지야 안녕"));
        String letterData = jdbc.queryForObject(
                "SELECT letter_data::text FROM letters WHERE letter_id = ?", String.class, draft.letterId());
        assertThat(letterData).contains("\"v\": 1").doesNotContain("혜지야");
        String envelope = jdbc.queryForObject(
                "SELECT envelope::text FROM letters WHERE letter_id = ?", String.class, draft.letterId());
        assertThat(envelope).contains("SOCK");
    }

    @Test
    void 본문이_없으면_letter_data는_null이다() {
        LetterService.Draft draft = service.createDraft(friend, mapId, null, null, null);

        assertThat(jdbc.queryForObject("SELECT letter_data IS NULL AND envelope IS NULL FROM letters WHERE letter_id = ?",
                Boolean.class, draft.letterId())).isTrue();
    }

    @Test
    void 쓰던_초안이_있으면_새로_만들지_않고_그대로_돌려준다() {
        LetterService.Draft first = service.createDraft(friend, mapId, null, null, null);

        LetterService.Draft again = service.createDraft(friend, mapId, null, null, null);

        assertThat(again.created()).isFalse();
        assertThat(again.letterId()).isEqualTo(first.letterId());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class)).isEqualTo(1);
    }

    @Test
    void 다른_사람이_쓰면_다음_산타_번호를_받는다() {
        service.createDraft(friend, mapId, null, null, null);

        LetterService.Draft second = service.createDraft(owner, mapId, null, null, null);

        assertThat(second.senderNickname()).isEqualTo("산타 2");
    }

    @Test
    void 닉네임을_다시_뽑으면_새_번호가_바로_저장된다() {
        service.createDraft(owner, mapId, null, null, null);
        LetterService.Draft mine = service.createDraft(friend, mapId, null, null, null);

        String nickname = service.rerollNickname(friend, mine.letterId());

        assertThat(nickname).isEqualTo("산타 3");
        assertThat(jdbc.queryForObject("SELECT sender_nickname FROM letters WHERE letter_id = ?",
                String.class, mine.letterId())).isEqualTo("산타 3");
    }

    @Test
    void 남의_편지_닉네임은_바꿀_수_없다() {
        LetterService.Draft mine = service.createDraft(friend, mapId, null, null, null);

        assertCode(() -> service.rerollNickname(owner, mine.letterId()), LetterErrorCode.NOT_LETTER_OWNER);
    }

    @Test
    void 없는_편지의_닉네임은_LETTER_NOT_FOUND() {
        assertCode(() -> service.rerollNickname(friend, 999_999L), LetterErrorCode.LETTER_NOT_FOUND);
    }

    @Test
    void 봉인된_편지의_닉네임은_바꿀_수_없다() {
        LetterService.Draft mine = service.createDraft(friend, mapId, null, null, null);
        jdbc.update("UPDATE letters SET status = 'SEALED', sealed_at = now() WHERE letter_id = ?", mine.letterId());

        assertCode(() -> service.rerollNickname(friend, mine.letterId()), LetterErrorCode.ALREADY_SEALED);
    }

    @Test
    void milemapId가_없으면_DISTANCE_LETTER_CLOSED() {
        assertCode(() -> service.createDraft(friend, null, null, null, null), LetterErrorCode.DISTANCE_LETTER_CLOSED);
    }

    @Test
    void 없는_마일맵이면_MAILBOX_NOT_FOUND() {
        assertCode(() -> service.createDraft(friend, UUID.randomUUID().toString(), null, null, null),
                LetterErrorCode.MAILBOX_NOT_FOUND);
        assertCode(() -> service.createDraft(friend, "not-a-uuid", null, null, null),
                LetterErrorCode.MAILBOX_NOT_FOUND);
    }

    @Test
    void 열리는_시각이_되면_MAILBOX_CLOSED() {
        when(clock.instant()).thenReturn(OPENS_AT);

        assertCode(() -> service.createDraft(friend, mapId, null, null, null), LetterErrorCode.MAILBOX_CLOSED);
        assertThat(List.of(jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class))).containsExactly(0);
    }

    @Test
    void 산타_번호가_겹치면_다음_번호로_다시_시도해_성공한다() {
        service.createDraft(friend, mapId, null, null, null); // 산타 1
        clearInvocations(letters);
        // 첫 시도에서 "쓰인 번호가 없다"고 잘못 세어 산타 1을 또 잡게 만든다 → 고유 인덱스 충돌. 다시 셀 땐 1
        doReturn(0, 1).when(letters).maxSantaNumber(anyLong());

        LetterService.Draft second = service.createDraft(owner, mapId, null, null, null);

        assertThat(second.senderNickname()).isEqualTo("산타 2");
        verify(letters, times(2)).maxSantaNumber(anyLong());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class)).isEqualTo(2);
    }

    @Test
    void 닉네임_충돌이_5번_이어지면_NICKNAME_ALLOCATION_FAILED() {
        service.createDraft(friend, mapId, null, null, null);
        clearInvocations(letters);
        doReturn(0).when(letters).maxSantaNumber(anyLong()); // 계속 0이라고 답해 매번 산타 1과 충돌

        assertCode(() -> service.createDraft(owner, mapId, null, null, null),
                LetterErrorCode.NICKNAME_ALLOCATION_FAILED);
        verify(letters, times(5)).maxSantaNumber(anyLong());
    }

    @Test
    void 닉네임_충돌이_아닌_제약_위반은_재시도하지_않고_그대로_던진다() {
        assertThatThrownBy(() -> service.createDraft(999_999L, mapId, null, null, null)) // 없는 사용자: FK 위반
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(letters, times(1)).maxSantaNumber(anyLong());
    }

    private void assertCode(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
