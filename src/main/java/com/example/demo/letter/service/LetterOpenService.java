package com.example.demo.letter.service;

import static com.example.demo.letter.exception.LetterErrorCode.*;

import com.example.demo.delivery.domain.Delivery;
import com.example.demo.delivery.repository.DeliveryRepository;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.reward.service.RewardService;
import com.example.demo.photo.PhotoReadUrls;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 받은 편지 열기(POST /api/letters/{id}/open). 권한과 시간은 deliveries와 서버 시각으로만 판단한다. */
@Service
@RequiredArgsConstructor
public class LetterOpenService {

    private final DeliveryRepository deliveries;
    private final LetterDataCipher cipher;
    private final PhotoReadUrls photoUrls;
    private final ObjectMapper json;
    private final Clock clock;
    private final RewardService rewards;

    private static final ZoneId KST = ZoneId.of("Asia/Seoul"); // 명세: 모든 시각은 KST 오프셋(+09:00) 포함

    public record Photo(String url, JsonNode layout) {}

    public record Opened(String senderNickname, String recipientName, String envelopeDesign, JsonNode envelopeDecoration,
                         String envelopeImageUrl, String content, String hanmadi, Photo photo,
                         String departureSigunguCode, String arrivalSigunguCode, OffsetDateTime departedAt,
                         OffsetDateTime arrivedAt, Integer rewardKind) {}

    /** 판정 순서: 없는 편지·배송(404) → 받는 사람 아님(403) → 도착 전(409). 처음 열 때만 first_opened_at을 남긴다. */
    @Transactional
    public Opened open(Long userId, Long letterId) {
        Delivery d = deliveries.findByLetterId(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        if (!d.getRecipient().getId().equals(userId)) throw new LetterException(NOT_RECIPIENT);
        Instant now = clock.instant();
        if (now.isBefore(d.getArrivedAt())) throw new LetterException(NOT_YET_ARRIVED);

        Letter letter = d.getLetter();
        boolean firstOpen = letter.getFirstOpenedAt() == null;
        letter.markFirstOpened(now);
        // 첫 개봉일 때만 보상을 본다. 지급된 종류가 없으면 null.
        Integer rewardKind = firstOpen
                ? rewards.grantFirstOpen(userId, letterId, letter.getDepartureSigunguCode(), now).orElse(null)
                : null;

        JsonNode envelope = letter.getEnvelope() == null ? null : json.readTree(letter.getEnvelope());
        JsonNode data = letter.getLetterData() == null ? null : json.readTree(cipher.decrypt(letter.getLetterData()));
        Photo photo = data != null && data.hasNonNull("photoKey")
                ? new Photo(photoUrls.urlOrNull(data.get("photoKey").asString()), data.get("photoLayout")) : null;
        return new Opened(letter.getSenderNickname(), letter.getMileMap().getName(),
                text(envelope, "design"), envelope == null ? null : envelope.get("decoration"),
                photoUrls.urlOrNull(text(envelope, "envelopeImageKey")), text(data, "content"), null, photo,
                letter.getDepartureSigunguCode(), d.getArrivalSigunguCode(),
                letter.getSealedAt().atZone(KST).toOffsetDateTime(), d.getArrivedAt().atZone(KST).toOffsetDateTime(), rewardKind);
    }

    private static String text(JsonNode node, String field) {
        return node != null && node.hasNonNull(field) ? node.get(field).asString() : null;
    }
}
