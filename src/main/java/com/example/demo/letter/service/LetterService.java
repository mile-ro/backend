package com.example.demo.letter.service;

import static com.example.demo.letter.exception.LetterErrorCode.*;

import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 산타 번호가 겹치면 DB 고유 인덱스(letters_map_nickname_uq)가 막는다. 그 예외는 트랜잭션을 못 쓰게 만들므로
 * 재시도는 트랜잭션 바깥 루프에서 하고, 시도 한 번이 트랜잭션 하나다.
 */
@Service
@RequiredArgsConstructor
public class LetterService {

    private static final int MAX_ATTEMPTS = 5;
    private static final String NICKNAME_UNIQUE_INDEX = "letters_map_nickname_uq";

    private final LetterRepository letters;
    private final MileMapRepository mileMaps;
    private final UserRepository users;
    private final LetterDataCipher cipher;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;

    public record Draft(Long letterId, String senderNickname, boolean created) {}

    /** 편지 초안 만들기. 쓰던 초안이 있으면 새로 만들지 않고 그대로 돌려준다(created=false). */
    public Draft createDraft(Long userId, String milemapPublicId, String envelopeDesign,
                             JsonNode envelopeDecoration, String content) {
        if (milemapPublicId == null) throw new LetterException(DISTANCE_LETTER_CLOSED);
        java.util.UUID publicId = parseUuid(milemapPublicId);
        return retryOnNicknameConflict(() -> tx.execute(s ->
                createOnce(userId, publicId, envelopeDesign, envelopeDecoration, content)));
    }

    public String rerollNickname(Long userId, Long letterId) {
        return retryOnNicknameConflict(() -> tx.execute(s -> rerollOnce(userId, letterId)));
    }

    private Draft createOnce(Long userId, java.util.UUID publicId, String design, JsonNode decoration, String content) {
        MileMap map = mileMaps.findByPublicId(publicId).orElseThrow(() -> new LetterException(MAILBOX_NOT_FOUND));
        Instant now = clock.instant();
        if (!now.isBefore(map.getOpensAt())) throw new LetterException(MAILBOX_CLOSED);

        var existing = letters.findFirstBySenderIdAndMileMapIdAndStatusOrderByIdDesc(
                userId, map.getId(), LetterStatus.DRAFT);
        if (existing.isPresent()) {
            Letter l = existing.get();
            return new Draft(l.getId(), l.getSenderNickname(), false);
        }

        Letter letter = letters.saveAndFlush(Letter.createMailbox(
                users.getReferenceById(userId), nickname(map), map,
                envelope(design, decoration), encryptedContent(content), now));
        return new Draft(letter.getId(), letter.getSenderNickname(), true);
    }

    private String rerollOnce(Long userId, Long letterId) {
        Letter letter = letters.findById(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        if (!letter.getSender().getId().equals(userId)) throw new LetterException(NOT_LETTER_OWNER);
        if (letter.getMileMap() == null) throw new LetterException(LETTER_NOT_FOUND); // 1:1 편지엔 산타 번호가 없다
        letter.changeNickname(nickname(letter.getMileMap()), clock.instant());
        letters.flush();
        return letter.getSenderNickname();
    }

    // ponytail: max+1이라 번호는 늘기만 한다. 마일맵당 편지 수가 적어 쿼리 한 번이면 충분, 많아지면 시퀀스로 바꾼다.
    private String nickname(MileMap map) {
        return "산타 " + (letters.maxSantaNumber(map.getId()) + 1);
    }

    private String envelope(String design, JsonNode decoration) {
        if (design == null && decoration == null) return null;
        ObjectNode node = json.createObjectNode();
        if (design != null) node.put("design", design);
        if (decoration != null) node.set("decoration", decoration);
        return node.toString();
    }

    private String encryptedContent(String content) {
        if (content == null) return null;
        return cipher.encrypt(json.createObjectNode().put("content", content).toString());
    }

    private static java.util.UUID parseUuid(String s) {
        try {
            return java.util.UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            throw new LetterException(MAILBOX_NOT_FOUND);
        }
    }

    private static <T> T retryOnNicknameConflict(Supplier<T> attempt) {
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            try {
                return attempt.get();
            } catch (DataIntegrityViolationException e) {
                // 같은 시각에 같은 번호를 잡은 사람이 있다. 다시 세어서 다음 번호로 시도.
                // 다른 제약 위반(FK, 체크 제약 등)은 재시도로 풀리지 않으니 원인이 보이게 그대로 던진다.
                if (!isNicknameConflict(e)) throw e;
            }
        }
        throw new LetterException(NICKNAME_ALLOCATION_FAILED);
    }

    private static boolean isNicknameConflict(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof org.hibernate.exception.ConstraintViolationException c
                    && NICKNAME_UNIQUE_INDEX.equals(c.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
