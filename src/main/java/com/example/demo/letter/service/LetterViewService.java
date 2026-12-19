package com.example.demo.letter.service;

import static com.example.demo.letter.exception.LetterErrorCode.*;

import com.example.demo.delivery.domain.Delivery;
import com.example.demo.delivery.repository.DeliveryRepository;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.photo.PhotoReadUrls;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 편지 하나 보기(GET /api/letters/{id}). 쓰던 편지 불러오기와 봉인 확인 요약에 쓴다. */
@Service
@RequiredArgsConstructor
public class LetterViewService {

    private final LetterRepository letters;
    private final DeliveryRepository deliveries;
    private final LetterDataCipher cipher;
    private final PhotoReadUrls photoUrls;
    private final ObjectMapper json;
    private final Clock clock;

    private static final ZoneId KST = ZoneId.of("Asia/Seoul"); // 명세: 모든 시각은 KST 오프셋(+09:00) 포함

    public record Photo(String url, JsonNode layout) {}

    public record View(Long letterId, String senderNickname, String envelopeDesign, JsonNode envelopeDecoration,
                       String envelopeImageUrl, String content, Photo photo, String departureSigunguCode,
                       LetterStatus status, OffsetDateTime sealedAt,
                       @Schema(description = "캐릭터 얼굴의 임시 읽기 URL. 기본 얼굴이거나 열람 전이면 null", nullable = true)
                       String characterFaceUrl) {}

    /**
     * 쓴 사람은 언제나 본문·사진까지 본다. 받는 사람은 도착한 뒤에만 본문·사진을 보고, 도착 전엔 그 칸이 null이다.
     * 쓴 사람도 받는 사람도 아니면 403. 1:1 편지(마일맵 없음)는 이 API 대상이 아니라 404.
     */
    @Transactional
    public View view(Long userId, Long letterId) {
        // 얼굴을 교체하기 전에 읽기 URL 발급을 끝내야 이전 URL의 만료 시각을 보장할 수 있다.
        Letter letter = letters.findByIdForShare(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        if (letter.getMileMap() == null) throw new LetterException(LETTER_NOT_FOUND);

        boolean mine = letter.getSender().getId().equals(userId);
        boolean canReadBody = mine || isArrivedRecipient(letter, userId);
        if (!canReadBody && !isRecipient(letter, userId)) throw new LetterException(NOT_LETTER_OWNER);

        JsonNode envelope = letter.getEnvelope() == null ? null : json.readTree(letter.getEnvelope());
        String content = null;
        Photo photo = null;
        if (canReadBody && letter.getLetterData() != null) {
            JsonNode data = json.readTree(cipher.decrypt(letter.getLetterData()));
            content = data.hasNonNull("content") ? data.get("content").asString() : null;
            if (data.hasNonNull("photoKey")) {
                photo = new Photo(photoUrls.urlOrNull(data.get("photoKey").asString()), data.get("photoLayout"));
            }
        }
        return new View(letter.getId(), letter.getSenderNickname(),
                text(envelope, "design"), envelope == null ? null : envelope.get("decoration"),
                photoUrls.urlOrNull(text(envelope, "envelopeImageKey")), content, photo,
                letter.getDepartureSigunguCode(), letter.getStatus(),
                letter.getSealedAt() == null ? null : letter.getSealedAt().atZone(KST).toOffsetDateTime(),
                canReadBody ? photoUrls.urlOrNull(letter.getCharacterFaceKey()) : null);
    }

    private boolean isRecipient(Letter letter, Long userId) {
        return deliveries.findByLetterId(letter.getId()).map(d -> d.getRecipient().getId().equals(userId)).orElse(false);
    }

    private boolean isArrivedRecipient(Letter letter, Long userId) {
        Instant now = clock.instant();
        return deliveries.findByLetterId(letter.getId())
                .filter(d -> d.getRecipient().getId().equals(userId) && !now.isBefore(d.getArrivedAt()))
                .isPresent();
    }

    private static String text(JsonNode node, String field) {
        return node != null && node.hasNonNull(field) ? node.get(field).asString() : null;
    }
}
