package com.example.demo.milemap.service;

import static com.example.demo.milemap.exception.MileMapErrorCode.MAILBOX_NOT_FOUND;

import com.example.demo.delivery.domain.Delivery;
import com.example.demo.delivery.repository.DeliveryRepository;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapStatus;
import com.example.demo.milemap.domain.UnlockScore;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.photo.PhotoReadUrls;
import com.example.demo.sigungu.SigunguCatalog;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** GET /api/milemaps/{id}. 주인과 친구가 같은 주소로 보고, 주인일 때만 더 많이 보인다. */
@Service
@RequiredArgsConstructor
public class MileMapViewService {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final MileMapRepository mileMaps;
    private final LetterRepository letters;
    private final DeliveryRepository deliveries;
    private final PhotoReadUrls photoReadUrls;
    private final SigunguCatalog sigungus;
    private final ObjectMapper json;
    private final Clock clock;
    private final PlatformTransactionManager txManager;

    public record Pin(Long letterId, String senderNickname, String envelopeDesign, String envelopeImageUrl,
                      String departureSigunguCode, OffsetDateTime departedAt,
                      OffsetDateTime arrivedAt, OffsetDateTime openedAt) {}

    public record View(UUID milemapId, String name, MileMapStatus status, int letterCount,
                       String ownerSigunguCode, List<Pin> pins, boolean isOwner, int unlockScore) {}

    /**
     * @param viewerUserId 쿠키로 찾은 사용자 번호. 쿠키가 없거나 만료면 null(친구로 본다).
     */
    // 메서드 전체에 @Transactional을 걸지 않는다. 걸면 핀 만들기(JSON 파싱 등)가 끝날 때까지 DB 커넥션을 쥐고 있어서,
    // 핀이 많은 마일섬에 요청이 몰리면 커넥션 풀이 말라 다른 API까지 막힌다(#82).
    // 반대로 쿼리마다 따로 돌리면 요청당 커넥션을 여러 번 얻느라 풀이 찼을 때 줄을 여러 번 서므로,
    // DB 읽는 구간(load)만 짧은 읽기 트랜잭션 하나로 묶고 핀 만들기는 그 밖에서 한다.
    // 연관 엔티티는 id만 읽어서 트랜잭션이 끝난 뒤에도 지연 로딩이 일어나지 않는다.
    public View view(String milemapId, Long viewerUserId) {
        UUID publicId = parseUuid(milemapId);
        Loaded loaded = readOnly(() -> load(publicId));
        MileMap map = loaded.map();
        List<Letter> counted = loaded.counted();
        // getOwner().getId()는 지연 로딩 프록시에서도 users를 다시 조회하지 않는다.
        boolean isOwner = viewerUserId != null && viewerUserId.equals(map.getOwner().getId());

        int opened = (int) counted.stream().filter(l -> l.getFirstOpenedAt() != null).count();
        Instant now = clock.instant();
        MileMapStatus status = MileMapStatus.of(now, map.getOpensAt(), counted.size(), opened);
        List<Pin> pins = counted.stream()
                .map(l -> toPin(l, isOwner, loaded.deliveryByLetter().get(l.getId()), now)).toList();
        return new View(map.getPublicId(), map.getName(), status, counted.size(),
                map.getHomeSigunguCode(), pins, isOwner, unlockScore(counted));
    }

    private record Loaded(MileMap map, List<Letter> counted, Map<Long, Delivery> deliveryByLetter) {}

    /** 한 트랜잭션 안에서 읽는 것만 모은다. 같은 시점의 마일맵·편지·배송이라 서로 어긋나지 않는다. */
    private Loaded load(UUID publicId) {
        MileMap map = mileMaps.findByPublicId(publicId)
                .orElseThrow(() -> new MileMapException(MAILBOX_NOT_FOUND));
        List<Letter> counted = letters.findByMileMap_IdAndStatusAndHiddenAtIsNullOrderBySealedAtAscIdAsc(
                map.getId(), LetterStatus.SEALED);
        Map<Long, Delivery> deliveryByLetter = counted.isEmpty() ? Map.of()
                : deliveries.findByLetterIdIn(counted.stream().map(Letter::getId).toList()).stream()
                        .collect(Collectors.toMap(d -> d.getLetter().getId(), Function.identity()));
        return new Loaded(map, counted, deliveryByLetter);
    }

    private <T> T readOnly(Supplier<T> body) {
        TransactionTemplate template = new TransactionTemplate(txManager);
        template.setReadOnly(true);
        return template.execute(status -> body.get());
    }

    /** 랜드마크 해금 점수. 지도에 보이는 편지(센 대상)로만 계산한다. */
    private int unlockScore(List<Letter> counted) {
        return UnlockScore.of(counted.stream()
                .map(l -> new UnlockScore.Sent(l.getSender().getId(), l.getDepartureSigunguCode())).toList(), sigungus);
    }

    /**
     * 친구에게는 편지 번호와 열람 여부를 주지 않는다(편지 열기는 주인만). 나머지는 지도에 보이는 평문 정보.
     * arrivedAt은 이미 도착한 편지에만 값이 있다(아직 가는 중이면 null). 프론트는 null이면 이동 중으로 그린다.
     */
    private Pin toPin(Letter letter, boolean isOwner, Delivery delivery, Instant now) {
        JsonNode envelope = parseEnvelope(letter.getEnvelope());
        return new Pin(
                isOwner ? letter.getId() : null,
                letter.getSenderNickname(),
                textOrNull(envelope, "design"),
                photoReadUrls.urlOrNull(textOrNull(envelope, "envelopeImageKey")),
                letter.getDepartureSigunguCode(),
                letter.getSealedAt().atZone(KST).toOffsetDateTime(),
                arrived(delivery, now) ? delivery.getArrivedAt().atZone(KST).toOffsetDateTime() : null,
                isOwner && letter.getFirstOpenedAt() != null
                        ? letter.getFirstOpenedAt().atZone(KST).toOffsetDateTime() : null);
    }

    private static boolean arrived(Delivery delivery, Instant now) {
        return delivery != null && !now.isBefore(delivery.getArrivedAt());
    }

    private JsonNode parseEnvelope(String envelope) {
        if (envelope == null) return null;
        try {
            return json.readTree(envelope);
        } catch (JacksonException e) {
            return null; // 봉투 JSON이 깨져도 핀은 보여 준다(모양만 기본값)
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null) return null;
        JsonNode value = node.get(field);
        return value != null && value.isString() ? value.asString() : null;
    }

    /** UUID 모양이 아니어도 404. 다른 마일맵 API와 같은 규칙. */
    private static UUID parseUuid(String milemapId) {
        try {
            return UUID.fromString(milemapId);
        } catch (IllegalArgumentException e) {
            throw new MileMapException(MAILBOX_NOT_FOUND);
        }
    }
}
