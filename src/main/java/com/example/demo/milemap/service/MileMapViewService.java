package com.example.demo.milemap.service;

import static com.example.demo.milemap.exception.MileMapErrorCode.MAILBOX_NOT_FOUND;

import com.example.demo.delivery.domain.Delivery;
import com.example.demo.delivery.repository.DeliveryRepository;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.letter.repository.MapStamp;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapStatus;
import com.example.demo.milemap.domain.UnlockScore;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.photo.PhotoReadUrls;
import com.example.demo.sigungu.SigunguCatalog;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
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
    private static final int CACHE_MAX = 100; // 응답 하나가 핀 1,000개에 약 200KB. 메모리가 빠듯해 개수를 막는다
    /** 도착·개봉 시각처럼 DB가 안 바뀌어도 시간이 지나면 달라지는 값 때문에, 확인값이 같아도 이만큼 지나면 다시 만든다. */
    private static final Duration CACHE_TTL = Duration.ofSeconds(2);

    private final MileMapRepository mileMaps;
    private final LetterRepository letters;
    private final DeliveryRepository deliveries;
    private final PhotoReadUrls photoReadUrls;
    private final SigunguCatalog sigungus;
    private final ObjectMapper json;
    private final Clock clock;
    private final PlatformTransactionManager txManager;

    /** 짧게 들고 있는 만든 응답. 서버마다 따로 갖고, 요청마다 DB에 「바뀌었나」 물어 확인한다(#83). */
    private final Cache<String, Entry> cache = Caffeine.newBuilder().maximumSize(CACHE_MAX).build();

    public record Pin(Long letterId, String senderNickname, String envelopeDesign, String envelopeImageUrl,
                      String departureSigunguCode, OffsetDateTime departedAt,
                      OffsetDateTime arrivedAt, OffsetDateTime openedAt,
                      String characterFaceUrl) {}

    public record View(UUID milemapId, String name, MileMapStatus status, int letterCount,
                       String ownerSigunguCode, List<Pin> pins, boolean isOwner, int unlockScore) {}

    /** 캐시에 두는 완성본. 얼굴은 보는 사람마다 달라서 키만 들고 있다가 요청마다 본인 것에만 주소를 붙인다. */
    private record Built(View view, List<Long> senderIds, List<String> faceKeys) {}

    private record Head(MileMap map, MapStamp stamp) {}

    private record Sig(String name, Instant opensAt, String homeSigunguCode, MapStamp stamp) {}

    /** 캐시 한 칸. view는 만드는 중이어도 들어 있어서, 같은 확인값으로 몰린 요청은 같은 future를 기다린다. */
    private record Entry(Sig sig, Instant startedAt, CompletableFuture<Built> view) {
        /**
         * 같은 확인값이고, 만드는 중이거나 완료된 지 TTL이 안 지났으면 재사용한다.
         * 만드는 중인 것은 TTL로 판단하지 않는다. DB가 느려 2초를 넘겨도 새로 만들면 중복 조회가 쌓여 부하만 키운다.
         */
        boolean reusable(Sig now, Instant at) {
            if (!sig.equals(now)) return false;
            if (!view.isDone()) return true;
            return !at.isBefore(startedAt) && at.isBefore(startedAt.plus(CACHE_TTL));
        }
    }

    /**
     * 마일맵 보기. 만든 응답은 2초까지 재사용하되, 편지가 바뀌면 바로 다시 만든다.
     * @param viewerUserId 쿠키로 찾은 사용자 번호. 쿠키가 없거나 만료면 null(친구로 본다).
     */
    // 메서드 전체에 @Transactional을 걸지 않는다. 걸면 핀 만들기(JSON 파싱 등)가 끝날 때까지 DB 커넥션을 쥐고 있어서,
    // 핀이 많은 마일섬에 요청이 몰리면 커넥션 풀이 말라 다른 API까지 막힌다(#82).
    // 반대로 쿼리마다 따로 돌리면 요청당 커넥션을 여러 번 얻으므로, DB 읽는 구간만 짧은 읽기 트랜잭션으로 묶고
    // 핀 만들기는 그 밖에서 한다. 연관 엔티티는 id만 읽어서 트랜잭션이 끝난 뒤에도 지연 로딩이 일어나지 않는다.
    //
    // 만든 응답은 짧게 캐시하고, 요청마다 마일맵 정보와 편지 현황(확인값)만 읽어 바뀌었는지 본다(#83).
    // 그대로면 저장된 응답을 쓰고(편지 목록·배송을 읽지 않는다), 바뀌었으면 즉시 다시 만든다.
    public View view(String milemapId, Long viewerUserId) {
        UUID publicId = parseUuid(milemapId);
        Head head = readOnly(() -> {
            MileMap found = mileMaps.findByPublicId(publicId)
                    .orElseThrow(() -> new MileMapException(MAILBOX_NOT_FOUND));
            return new Head(found, letters.stampOf(found.getId(), LetterStatus.SEALED));
        });
        MileMap map = head.map();
        // getOwner().getId()는 지연 로딩 프록시에서도 users를 다시 조회하지 않는다.
        boolean isOwner = viewerUserId != null && viewerUserId.equals(map.getOwner().getId());

        // 확인값을 만들기 전에 읽어서, 만드는 사이에 편지가 바뀌면 다음 요청이 다시 만든다(오래된 값이 남지 않는다).
        Sig sig = new Sig(map.getName(), map.getOpensAt(), map.getHomeSigunguCode(), head.stamp());
        String key = map.getId() + (isOwner ? ":owner" : ":friend");

        // compute 안에서는 칸만 잡고(빈 future를 넣고) 실제 만들기는 밖에서 한다. compute는 같은 칸에 걸린 다른 마일맵까지
        // 잠그므로, 거기서 DB를 읽으면 풀이 마를 때 다른 마일맵 요청까지 같이 기다린다.
        // 같은 확인값으로 몰린 요청은 이미 들어 있는 future를 기다리니 계산은 한 번이다. 확인값이 다르면(그 사이 편지가 바뀜)
        // 만드는 중인 옛 것을 기다리지 않고 새로 만든다.
        Entry[] mine = new Entry[1];
        Entry entry = cache.asMap().compute(key, (k, old) -> {
            Instant now = clock.instant();
            if (old != null && old.reusable(sig, now)) return old;
            return mine[0] = new Entry(sig, now, new CompletableFuture<>());
        });
        if (entry == mine[0]) {
            try {
                entry.view().complete(build(map, isOwner, entry.startedAt()));
            } catch (RuntimeException | Error e) {
                // 칸을 먼저 지우고 실패를 알린다. 순서가 반대면 그 틈에 들어온 같은 확인값 요청이 이미 실패한 칸을 재사용한다
                cache.asMap().remove(key, entry); // 실패는 남기지 않는다. 다음 요청이 다시 시도한다
                entry.view().completeExceptionally(e);
                throw e;
            }
        }
        Built built = await(entry.view());
        return withMyFaces(built, viewerUserId);
    }

    /** 내가 보낸 편지의 핀에만 얼굴 주소를 붙인다. 남이 보낸 편지의 얼굴은 주인에게도 내려주지 않는다. */
    private View withMyFaces(Built built, Long viewerUserId) {
        View v = built.view();
        if (viewerUserId == null) return v;
        List<Pin> pins = new ArrayList<>(v.pins());
        for (int i = 0; i < pins.size(); i++) {
            if (!viewerUserId.equals(built.senderIds().get(i))) continue;
            Pin p = pins.get(i);
            pins.set(i, new Pin(p.letterId(), p.senderNickname(), p.envelopeDesign(), p.envelopeImageUrl(),
                    p.departureSigunguCode(), p.departedAt(), p.arrivedAt(), p.openedAt(),
                    photoReadUrls.urlOrNull(built.faceKeys().get(i))));
        }
        return new View(v.milemapId(), v.name(), v.status(), v.letterCount(), v.ownerSigunguCode(),
                pins, v.isOwner(), v.unlockScore());
    }

    private static <T> T await(CompletableFuture<T> future) {
        try {
            return future.join();
        } catch (CompletionException e) { // 다른 요청이 만들다 실패한 경우, 원래 예외로 돌려준다
            if (e.getCause() instanceof RuntimeException re) throw re;
            if (e.getCause() instanceof Error err) throw err;
            throw e;
        }
    }

    private Built build(MileMap map, boolean isOwner, Instant now) {
        // 편지와 배송은 한 트랜잭션에서 읽어 서로 어긋나지 않게 한다.
        Loaded loaded = readOnly(() -> load(map));
        List<Letter> counted = loaded.counted();
        int opened = (int) counted.stream().filter(l -> l.getFirstOpenedAt() != null).count();
        MileMapStatus status = MileMapStatus.of(now, map.getOpensAt(), counted.size(), opened);
        List<Pin> pins = counted.stream()
                .map(l -> toPin(l, isOwner, loaded.deliveryByLetter().get(l.getId()), now)).toList();
        View view = new View(map.getPublicId(), map.getName(), status, counted.size(),
                map.getHomeSigunguCode(), pins, isOwner, unlockScore(counted));
        return new Built(view, counted.stream().map(l -> l.getSender().getId()).toList(),
                counted.stream().map(Letter::getCharacterFaceKey).toList());
    }

    private record Loaded(List<Letter> counted, Map<Long, Delivery> deliveryByLetter) {}

    private Loaded load(MileMap map) {
        List<Letter> counted = letters.findByMileMap_IdAndStatusAndHiddenAtIsNullOrderBySealedAtAscIdAsc(
                map.getId(), LetterStatus.SEALED);
        Map<Long, Delivery> deliveryByLetter = counted.isEmpty() ? Map.of()
                : deliveries.findByLetterIdIn(counted.stream().map(Letter::getId).toList()).stream()
                        .collect(Collectors.toMap(d -> d.getLetter().getId(), Function.identity()));
        return new Loaded(counted, deliveryByLetter);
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
                        ? letter.getFirstOpenedAt().atZone(KST).toOffsetDateTime() : null,
                null);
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
