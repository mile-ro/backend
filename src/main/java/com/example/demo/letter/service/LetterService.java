package com.example.demo.letter.service;

import static com.example.demo.letter.exception.LetterErrorCode.*;

import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letter.domain.NicknamePool;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Service
@RequiredArgsConstructor
public class LetterService {

    private final LetterRepository letters;
    private final MileMapRepository mileMaps;
    private final UserRepository users;
    private final LetterDataCipher cipher;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;

    private static final int MAX_DECORATION_CHARS = 16_384;
    private static final String ONE_DRAFT_INDEX = "letters_one_draft_per_map_uq";

    public record Draft(Long letterId, String senderNickname, boolean created) {}

    /**
     * 편지 초안 만들기. 쓰던 초안이 있으면 새로 만들지 않고 그대로 돌려준다(created=false).
     * 같은 사용자가 동시에 두 번 부르면 DB 고유 인덱스(letters_one_draft_per_map_uq)가 하나를 막는다. 그 예외는 트랜잭션을
     * 못 쓰게 만들므로, 새 트랜잭션으로 다시 시도하면 먼저 만들어진 초안을 찾아 돌려준다.
     */
    public Draft createDraft(Long userId, String milemapPublicId, String design,
                             JsonNode decoration, String content) {
        if (milemapPublicId == null) throw new LetterException(DISTANCE_LETTER_CLOSED);
        validateDecoration(decoration);
        try {
            return tx.execute(s -> createOnce(userId, milemapPublicId, design, decoration, content));
        } catch (DataIntegrityViolationException e) {
            if (!isDuplicateDraft(e)) throw e; // FK 위반 같은 다른 제약은 재시도로 풀리지 않으니 그대로 던진다
            return tx.execute(s -> createOnce(userId, milemapPublicId, design, decoration, content));
        }
    }

    private Draft createOnce(Long userId, String milemapPublicId, String design, JsonNode decoration, String content) {
        MileMap map = mileMaps.findByPublicId(parseUuid(milemapPublicId)).orElseThrow(() -> new LetterException(MAILBOX_NOT_FOUND));
        // 주인은 자기 마일맵에 편지를 쓰지 않는다(프런트는 주인을 C03으로 보내지만 서버에서도 막는다). 닫힘(409)보다 먼저 본다.
        if (map.getOwner().getId().equals(userId)) throw new LetterException(MAILBOX_OWNER_CANNOT_WRITE);
        Instant now = clock.instant();
        if (!now.isBefore(map.getOpensAt())) throw new LetterException(MAILBOX_CLOSED);

        var existing = letters.findFirstBySenderIdAndMileMapIdAndStatusOrderByIdDesc(
                userId, map.getId(), LetterStatus.DRAFT);
        if (existing.isPresent()) {
            Letter l = existing.get();
            return new Draft(l.getId(), l.getSenderNickname(), false);
        }

        Letter letter = letters.saveAndFlush(Letter.createMailbox(
                users.getReferenceById(userId), nickname(map, null), map,
                envelope(design, decoration), encryptedContent(content), now));
        return new Draft(letter.getId(), letter.getSenderNickname(), true);
    }

    @Transactional
    public String rerollNickname(Long userId, Long letterId) {
        Letter letter = letters.findById(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        if (!letter.getSender().getId().equals(userId)) throw new LetterException(NOT_LETTER_OWNER);
        if (letter.getMileMap() == null) throw new LetterException(LETTER_NOT_FOUND); // 1:1 편지엔 풀 닉네임이 없다
        letter.changeNickname(nickname(letter.getMileMap(), letter.getSenderNickname()), clock.instant());
        return letter.getSenderNickname();
    }

    private String nickname(MileMap map, String current) {
        return NicknamePool.pick(letters.findNicknamesByMapId(map.getId()), current, ThreadLocalRandom.current());
    }

    /** 봉투 꾸미기는 평문 JSONB에 그대로 들어가므로 객체이고 너무 크지 않을 때만 받는다. null은 「없음」. */
    private static void validateDecoration(JsonNode decoration) {
        if (decoration == null || decoration.isNull()) return;
        if (!decoration.isObject() || decoration.toString().length() > MAX_DECORATION_CHARS) {
            throw new LetterException(INVALID_ENVELOPE_DECORATION);
        }
    }

    private static boolean isDuplicateDraft(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof org.hibernate.exception.ConstraintViolationException c
                    && ONE_DRAFT_INDEX.equals(c.getConstraintName())) {
                return true;
            }
        }
        return false;
    }

    private String envelope(String design, JsonNode decoration) {
        boolean hasDecoration = decoration != null && !decoration.isNull();
        if (design == null && !hasDecoration) return null;
        ObjectNode node = json.createObjectNode();
        if (design != null) node.put("design", design);
        if (hasDecoration) node.set("decoration", decoration);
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
}
