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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
    private final Clock clock;

    public record Draft(Long letterId, String senderNickname, boolean created) {}

    /** 편지 초안 만들기. 쓰던 초안이 있으면 새로 만들지 않고 그대로 돌려준다(created=false). */
    @Transactional
    public Draft createDraft(Long userId, String milemapPublicId, String design,
                             JsonNode decoration, String content) {
        if (milemapPublicId == null) throw new LetterException(DISTANCE_LETTER_CLOSED);
        MileMap map = mileMaps.findByPublicId(parseUuid(milemapPublicId)).orElseThrow(() -> new LetterException(MAILBOX_NOT_FOUND));
        Instant now = clock.instant();
        if (!now.isBefore(map.getOpensAt())) throw new LetterException(MAILBOX_CLOSED);

        var existing = letters.findFirstBySenderIdAndMileMapIdAndStatusOrderByIdDesc(
                userId, map.getId(), LetterStatus.DRAFT);
        if (existing.isPresent()) {
            Letter l = existing.get();
            return new Draft(l.getId(), l.getSenderNickname(), false);
        }

        Letter letter = letters.save(Letter.createMailbox(
                users.getReferenceById(userId), nickname(map), map,
                envelope(design, decoration), encryptedContent(content), now));
        return new Draft(letter.getId(), letter.getSenderNickname(), true);
    }

    @Transactional
    public String rerollNickname(Long userId, Long letterId) {
        Letter letter = letters.findById(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        if (!letter.getSender().getId().equals(userId)) throw new LetterException(NOT_LETTER_OWNER);
        if (letter.getMileMap() == null) throw new LetterException(LETTER_NOT_FOUND); // 1:1 편지엔 풀 닉네임이 없다
        letter.changeNickname(nickname(letter.getMileMap()), clock.instant());
        return letter.getSenderNickname();
    }

    private String nickname(MileMap map) {
        return NicknamePool.pick(letters.findNicknamesByMapId(map.getId()), ThreadLocalRandom.current());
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
}
