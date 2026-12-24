package com.example.demo.letter.service;

import static com.example.demo.letter.exception.LetterErrorCode.*;

import com.example.demo.delivery.domain.Delivery;
import com.example.demo.delivery.repository.DeliveryRepository;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letter.domain.NicknamePool;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.photo.CharacterFaces;
import com.example.demo.photo.PhotoStorage;
import com.example.demo.photo.exception.PhotoErrorCode;
import com.example.demo.photo.exception.PhotoException;
import com.example.demo.sigungu.SigunguCatalog;
import com.example.demo.sigungu.exception.SigunguException;
import com.example.demo.user.repository.UserRepository;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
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
    private final DeliveryRepository deliveries;
    private final PhotoStorage photoStorage;
    private final CharacterFaces characterFaces;

    private static final int MAX_DECORATION_CHARS = 16_384;
    private static final int MAX_CONTENT_CHARS = 1_000;
    private static final int MAX_STICKERS = 50;
    private static final double MAX_COORD = 1_000_000;
    private static final Pattern DESIGN = Pattern.compile("^[A-Za-z0-9_-]{1,30}$");
    private static final Pattern STICKER_KEY = Pattern.compile("^[A-Za-z0-9_-]{1,50}$");
    private static final Set<String> STICKER_FIELDS = Set.of("key", "x", "y", "scale", "rotation");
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

        // 같은 세션(사용자)이 한 마일맵에 여러 통 보내지 못하게 한다. 쓰던 초안을 돌려주기 전에 본다:
        // 이 규칙 전에 「봉인한 편지 + 새 초안」을 만들어 둔 사람이 그 초안으로 두 번째 편지를 보내지 못하게. 봉인 때도 한 번 더 본다
        if (letters.existsBySenderIdAndMileMapIdAndStatus(userId, map.getId(), LetterStatus.SEALED)) {
            throw new LetterException(ALREADY_WROTE);
        }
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
                        JsonNode envelopeDecoration, String envelopeImageKey, String sigunguCode, String photoKey,
                        String senderNickname,
                        @Schema(description = "CHARACTER_FACE 업로드 응답의 key. 생략하면 기존 얼굴 유지")
                        String characterFaceKey) {
        public Patch(String content, JsonNode photoLayout, String envelopeDesign,
                     JsonNode envelopeDecoration, String envelopeImageKey, String sigunguCode) {
            this(content, photoLayout, envelopeDesign, envelopeDecoration, envelopeImageKey, sigunguCode, null, null);
        }

        public Patch(String content, JsonNode photoLayout, String envelopeDesign,
                     JsonNode envelopeDecoration, String envelopeImageKey, String sigunguCode, String photoKey) {
            this(content, photoLayout, envelopeDesign, envelopeDecoration, envelopeImageKey, sigunguCode, photoKey, null);
        }

        public Patch(String content, JsonNode photoLayout, String envelopeDesign,
                     JsonNode envelopeDecoration, String envelopeImageKey, String sigunguCode, String photoKey,
                     String senderNickname) {
            this(content, photoLayout, envelopeDesign, envelopeDecoration, envelopeImageKey, sigunguCode, photoKey,
                    senderNickname, null);
        }

        public Patch { // JSON null은 NullNode로 들어오므로 「안 보냄」과 같게 본다
            if (photoLayout != null && photoLayout.isNull()) photoLayout = null;
            if (envelopeDecoration != null && envelopeDecoration.isNull()) envelopeDecoration = null;
        }
    }

    /**
     * 편지 임시 저장. 본문·사진 위치는 letter_data(암호화)에 병합하고, 봉투와 출발 지역은 평문 칸에 쓴다.
     * 판정 순서: 없는 편지(404) → 내 편지 아님(403) → 봉인됨(409) → 열리는 시각 지남(409 MAILBOX_CLOSED) → 값 검증(400) → 닉네임(400). 검증에 걸리면 아무것도 저장하지 않는다.
     */
    public void saveDraft(Long userId, Long letterId, Patch p) {
        if (p.characterFaceKey() == null) {
            tx.executeWithoutResult(s -> saveLocked(userId, letterId, p));
            return;
        }
        // 얼굴 첨부는 S3를 읽고 쓰므로 편지 행 락 밖에서 먼저 끝낸다. 락 안에서는 DB만 바꾼다.
        // 순서가 S3 먼저, DB 나중인 이유: 중간에 실패해도 남는 건 안 쓰는 파일뿐이다(만료 정리가 지운다).
        String currentFace = tx.execute(s -> {
            s.setRollbackOnly(); // 싼 검증만 하고 아무것도 저장하지 않는다
            return precheckFace(userId, letterId, p);
        });
        boolean copied = characterFaces.prepare(letterId, currentFace, p.characterFaceKey());
        try {
            tx.executeWithoutResult(s -> saveLocked(userId, letterId, p));
        } catch (RuntimeException e) {
            if (copied) characterFaces.discardIfUnreachable(p.characterFaceKey());
            throw e;
        }
    }

    /** 락 없이 판정 순서(404 → 403 → 409 → 값 400 → 닉네임 400)만 미리 확인하고 지금 붙은 얼굴 key를 돌려준다. */
    private String precheckFace(Long userId, Long letterId, Patch p) {
        Letter letter = letters.findById(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        letter.requireEditableMailbox(userId, clock.instant());
        validateValues(letterId, p);
        if (p.senderNickname() != null) letter.changeNickname(p.senderNickname().strip(), clock.instant()); // 롤백되어 저장되지 않는다
        return letter.getCharacterFaceKey();
    }

    private void saveLocked(Long userId, Long letterId, Patch p) {
        Letter letter = letters.findByIdForUpdate(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND)); // 동시 저장이 서로의 칸을 덮지 않게 줄 세운다
        letter.requireEditableMailbox(userId, clock.instant());

        validate(letterId, p);
        if (p.senderNickname() != null) letter.changeNickname(p.senderNickname().strip(), clock.instant()); // 직접 적은 닉네임(빈 값 · 10자 초과면 400, 같은 트랜잭션이라 아무것도 저장 안 됨)
        letter.saveDraft(mergeEnvelope(letter.getEnvelope(), p), mergeData(letter.getLetterData(), p),
                p.sigunguCode(), clock.instant());
        if (p.characterFaceKey() != null) characterFaces.attach(letter, p.characterFaceKey());
    }

    @Transactional
    public void removeCharacterFace(Long userId, Long letterId) {
        Letter letter = letters.findByIdForUpdate(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        letter.requireEditableMailbox(userId, clock.instant());
        characterFaces.detach(letter);
    }

    /**
     * 봉인. 한 트랜잭션에서 편지를 SEALED로 바꾸고 마일맵 주인에게 가는 deliveries 한 줄을 만든다.
     * 판정 순서는 saveDraft와 같다: 없음(404) → 내 편지 아님(403) → 봉인됨(409) → 닫힘(409) → 빈 칸(400) → 이미 보냄(409).
     */
    @Transactional
    public void seal(Long userId, Long letterId) {
        Letter letter = letters.findByIdForUpdate(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        if (!letter.getSender().getId().equals(userId)) throw new LetterException(NOT_LETTER_OWNER);
        if (letter.getMileMap() == null) throw new LetterException(LETTER_NOT_FOUND);
        if (letter.getStatus() == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        MileMap map = letter.getMileMap();
        Instant now = clock.instant();
        if (!now.isBefore(map.getOpensAt())) throw new LetterException(MAILBOX_CLOSED);
        if (!hasContent(letter) || letter.getDepartureSigunguCode() == null) throw new LetterException(MISSING_FIELDS);
        // 초안은 사람·마일맵당 하나(V6 인덱스)라서, 봉인할 때 이미 보낸 편지가 없으면 두 통이 될 수 없다.
        // 관리자가 지운 편지를 동시에 되돌리는 경우와 엇갈리지 않게 같은 잠금 안에서 본다
        letters.lockOneLetter(userId, map.getId());
        if (letters.existsBySenderIdAndMileMapIdAndStatus(userId, map.getId(), LetterStatus.SEALED)) {
            throw new LetterException(ALREADY_WROTE);
        }

        letter.sealMailbox(now);
        deliveries.save(Delivery.create(letter, map.getOwner(), map.getHomeSigunguCode(), map.getOpensAt(), now));
    }

    /** 본문이 비어 있지 않은지. 암호화된 값을 풀어서 본다. */
    private boolean hasContent(Letter letter) {
        if (letter.getLetterData() == null) return false;
        JsonNode c = json.readTree(cipher.decrypt(letter.getLetterData())).get("content");
        return c != null && c.isString() && !c.asString().isBlank();
    }

    private void validate(Long letterId, Patch p) {
        validateValues(letterId, p);
        validatePhotoKey(letterId, p.photoKey());
    }

    /** 외부 호출 없는 값 검증. */
    private void validateValues(Long letterId, Patch p) {
        if (p.content() != null && p.content().length() > MAX_CONTENT_CHARS) throw new LetterException(CONTENT_TOO_LONG);
        if (p.sigunguCode() != null) {
            try {
                sigungus.find(p.sigunguCode());
            } catch (SigunguException e) {
                throw new LetterException(INVALID_REGION);
            }
        }
        // 봉투 값은 평문 JSON으로 저장되어 지도 핀에 쓰이므로 허용 문자만 받는다(NUL·스크립트·경로 우회 차단).
        if (p.envelopeDesign() != null && !DESIGN.matcher(p.envelopeDesign()).matches()) throw new LetterException(INVALID_ENVELOPE);
        validateEnvelopeDecoration(p.envelopeDecoration());
        String key = p.envelopeImageKey();
        if (key != null && !Pattern.compile("^letters/" + letterId + "/envelope/[A-Za-z0-9-]{1,64}\\.(jpg|png|webp)$").matcher(key).matches()) {
            throw new LetterException(INVALID_ENVELOPE);
        }
        validatePhotoLayout(p.photoLayout());
    }

    /** 사진 key는 이 편지의 사진 폴더 것만 받고(남의 사진 붙이기 차단), 실제로 올라가 있는지 S3에서 확인한다(없으면 404 PHOTO_NOT_UPLOADED). */
    private void validatePhotoKey(Long letterId, String key) {
        if (key == null) return;
        PhotoStorage.validateKey(key);
        if (!key.startsWith("letters/" + letterId + "/photo/")) throw new PhotoException(PhotoErrorCode.INVALID_PHOTO_KEY);
        photoStorage.confirm(key);
    }

    /** 사진 위치는 {x,y,scale}만, 모두 유한한 숫자여야 한다. 다른 칸은 받지 않는다. */
    private static void validatePhotoLayout(JsonNode l) {
        if (l == null) return;
        boolean ok = l.isObject() && l.size() == 3 && isCoord(l.get("x")) && isCoord(l.get("y")) && isCoord(l.get("scale"));
        if (!ok) throw new LetterException(INVALID_PHOTO_LAYOUT);
    }

    private static boolean isCoord(JsonNode n) {
        return n != null && n.isNumber() && Math.abs(n.asDouble()) <= MAX_COORD; // 1e999 같은 값은 Infinity가 되어 걸러진다
    }

    /** 꾸미기는 {"stickers":[{key,x,y,scale?,rotation?}]}만 받는다. 스티커는 최대 50개, 그 밖의 필드는 거절. */
    private static void validateEnvelopeDecoration(JsonNode decoration) {
        if (decoration == null) return;
        if (!decoration.isObject() || decoration.toString().length() > MAX_DECORATION_CHARS) throw new LetterException(INVALID_ENVELOPE);
        for (String field : decoration.propertyNames()) {
            if (!field.equals("stickers")) throw new LetterException(INVALID_ENVELOPE);
        }
        JsonNode stickers = decoration.path("stickers");
        if (stickers.isMissingNode()) return;
        if (!stickers.isArray() || stickers.size() > MAX_STICKERS) throw new LetterException(INVALID_ENVELOPE);
        for (JsonNode s : stickers) {
            boolean ok = s.isObject() && s.path("key").isString() && STICKER_KEY.matcher(s.get("key").asString()).matches()
                    && isCoord(s.get("x")) && isCoord(s.get("y"))
                    && (!s.has("scale") || isCoord(s.get("scale"))) && (!s.has("rotation") || isCoord(s.get("rotation")));
            if (ok) {
                for (String field : s.propertyNames()) {
                    if (!STICKER_FIELDS.contains(field)) ok = false;
                }
            }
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
        if (p.content() == null && p.photoLayout() == null && p.photoKey() == null) return null;
        ObjectNode data = stored == null ? json.createObjectNode() : (ObjectNode) json.readTree(cipher.decrypt(stored));
        if (p.content() != null) data.put("content", p.content());
        if (p.photoLayout() != null) data.set("photoLayout", p.photoLayout());
        if (p.photoKey() != null) data.put("photoKey", p.photoKey());
        return cipher.encrypt(data.toString());
    }

    /** 닉네임 다시 뽑기. 판정 순서는 saveDraft와 같다. */
    @Transactional
    public String rerollNickname(Long userId, Long letterId) {
        Letter letter = letters.findByIdForUpdate(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND)); // 동시 저장이 서로의 칸을 덮지 않게 줄 세운다
        letter.requireEditableMailbox(userId, clock.instant());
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
