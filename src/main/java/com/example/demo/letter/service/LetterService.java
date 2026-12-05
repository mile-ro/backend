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
import com.example.demo.sigungu.SigunguCatalog;
import com.example.demo.sigungu.exception.SigunguException;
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
    private final SigunguCatalog sigungus;
    private final Clock clock;

    private static final int MAX_DECORATION_CHARS = 16_384;
    private static final int MAX_CONTENT_CHARS = 1_000;
    private static final int MAX_DESIGN_CHARS = 30;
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

    /** PATCH 본문. 보낸 칸(null이 아닌 칸)만 바뀐다. */
    public record Patch(String content, JsonNode photoLayout, String envelopeDesign,
                        JsonNode envelopeDecoration, String envelopeImageKey, String sigunguCode) {
        public Patch { // JSON null은 NullNode로 들어오므로 「안 보냄」과 같게 본다
            if (photoLayout != null && photoLayout.isNull()) photoLayout = null;
            if (envelopeDecoration != null && envelopeDecoration.isNull()) envelopeDecoration = null;
        }
    }

    /**
     * 편지 임시 저장. 본문·사진 위치는 letter_data(암호화)에 병합하고, 봉투와 출발 지역은 평문 칸에 쓴다.
     * 판정 순서: 없는 편지(404) → 내 편지 아님(403) → 봉인됨(409) → 값 검증(400). 검증에 걸리면 아무것도 저장하지 않는다.
     */
    @Transactional
    public void saveDraft(Long userId, Long letterId, Patch p) {
        Letter letter = letters.findById(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        if (!letter.getSender().getId().equals(userId)) throw new LetterException(NOT_LETTER_OWNER);
        if (letter.getMileMap() == null) throw new LetterException(LETTER_NOT_FOUND); // 1:1 편지는 이 API 대상이 아니다
        if (letter.getStatus() == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);

        validate(letterId, p);
        letter.saveDraft(mergeEnvelope(letter.getEnvelope(), p), mergeData(letter.getLetterData(), p),
                p.sigunguCode(), clock.instant());
    }

    private void validate(Long letterId, Patch p) {
        if (p.content() != null && p.content().length() > MAX_CONTENT_CHARS) throw new LetterException(CONTENT_TOO_LONG);
        if (p.sigunguCode() != null) {
            try {
                sigungus.find(p.sigunguCode());
            } catch (SigunguException e) {
                throw new LetterException(INVALID_REGION);
            }
        }
        if (p.envelopeDesign() != null && (p.envelopeDesign().isBlank() || p.envelopeDesign().length() > MAX_DESIGN_CHARS)) {
            throw new LetterException(INVALID_ENVELOPE);
        }
        validateStickers(p.envelopeDecoration());
        String prefix = "letters/" + letterId + "/envelope/";
        String key = p.envelopeImageKey();
        if (key != null && (!key.startsWith(prefix) || key.length() == prefix.length() || key.contains(".."))) {
            throw new LetterException(INVALID_ENVELOPE);
        }
        JsonNode l = p.photoLayout();
        if (l != null && !(l.isObject() && l.path("x").isNumber() && l.path("y").isNumber() && l.path("scale").isNumber())) {
            throw new LetterException(INVALID_PHOTO_LAYOUT);
        }
    }

    /** 꾸미기는 {"stickers":[{key,x,y,scale?,rotation?}]} 모양이어야 한다. 크기 제한은 만들 때와 같다. */
    private static void validateStickers(JsonNode decoration) {
        if (decoration == null) return;
        if (!decoration.isObject() || decoration.toString().length() > MAX_DECORATION_CHARS) {
            throw new LetterException(INVALID_ENVELOPE);
        }
        JsonNode stickers = decoration.path("stickers");
        if (stickers.isMissingNode()) return;
        if (!stickers.isArray()) throw new LetterException(INVALID_ENVELOPE);
        for (JsonNode s : stickers) {
            boolean ok = s.isObject() && s.path("key").isString() && !s.path("key").asString().isBlank()
                    && s.path("x").isNumber() && s.path("y").isNumber()
                    && (!s.has("scale") || s.get("scale").isNumber())
                    && (!s.has("rotation") || s.get("rotation").isNumber());
            if (!ok) throw new LetterException(INVALID_ENVELOPE);
        }
    }

    /** 보낸 봉투 칸만 덮어쓴 새 값. 보낸 칸이 없으면 null(= 그대로 둠). */
    private String mergeEnvelope(String current, Patch p) {
        if (p.envelopeDesign() == null && p.envelopeDecoration() == null && p.envelopeImageKey() == null) return null;
        ObjectNode node = current == null ? json.createObjectNode() : (ObjectNode) json.readTree(current);
        if (p.envelopeDesign() != null) node.put("design", p.envelopeDesign());
        if (p.envelopeDecoration() != null) node.set("decoration", p.envelopeDecoration());
        if (p.envelopeImageKey() != null) node.put("envelopeImageKey", p.envelopeImageKey());
        return node.toString();
    }

    /** 복호화한 letter_data에 보낸 칸만 덮어쓰고 다시 암호화한다. 보낸 칸이 없으면 null(= 그대로 둠). */
    private String mergeData(String stored, Patch p) {
        if (p.content() == null && p.photoLayout() == null) return null;
        ObjectNode data = stored == null ? json.createObjectNode() : (ObjectNode) json.readTree(cipher.decrypt(stored));
        if (p.content() != null) data.put("content", p.content());
        if (p.photoLayout() != null) data.set("photoLayout", p.photoLayout());
        return cipher.encrypt(data.toString());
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
