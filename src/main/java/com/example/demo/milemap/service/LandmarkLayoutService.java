package com.example.demo.milemap.service;

import static com.example.demo.milemap.exception.MileMapErrorCode.LANDMARK_LAYOUT_INVALID;
import static com.example.demo.milemap.exception.MileMapErrorCode.MAILBOX_NOT_FOUND;
import static com.example.demo.milemap.exception.MileMapErrorCode.NOT_MAILBOX_OWNER;

import com.example.demo.milemap.domain.LandmarkLayout;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.repository.MileMapLayoutRepository;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.sigungu.SigunguCatalog;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** 주인만 자기 마일맵의 장식 배치를 읽고 저장한다. */
@Service
@RequiredArgsConstructor
public class LandmarkLayoutService {

    private final MileMapRepository mileMaps;
    private final MileMapLayoutRepository layouts;
    private final SigunguCatalog sigungus;
    private final ObjectMapper json;
    private final Clock clock;

    @Transactional(readOnly = true)
    public LandmarkLayout get(String milemapId, long userId) {
        MileMap map = ownedMap(milemapId, userId);
        return layouts.findById(map.getId())
                .map(row -> json.readValue(row.getLayout(), LandmarkLayout.class))
                .orElse(LandmarkLayout.EMPTY);
    }

    @Transactional
    public LandmarkLayout save(String milemapId, long userId, LandmarkLayout raw) {
        MileMap map = ownedMap(milemapId, userId);
        LandmarkLayout layout = LandmarkLayout.validated(raw);
        // 5자리 모양만 맞는 없는 코드는 막는다(프론트는 모르는 코드를 그리지 않아 배치가 조용히 사라진다).
        if (layout.placements().values().stream().anyMatch(p -> !sigungus.contains(p.code()))) {
            throw new MileMapException(LANDMARK_LAYOUT_INVALID);
        }
        String text = json.writeValueAsString(layout);
        layouts.upsert(map.getId(), text, clock.instant());
        return layout;
    }

    private MileMap ownedMap(String milemapId, long userId) {
        MileMap map = mileMaps.findByPublicId(parseUuid(milemapId))
                .orElseThrow(() -> new MileMapException(MAILBOX_NOT_FOUND));
        if (!map.getOwner().getId().equals(userId)) throw new MileMapException(NOT_MAILBOX_OWNER);
        return map;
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
