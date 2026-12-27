package com.example.demo.milemap.service;

import static com.example.demo.milemap.exception.MileMapErrorCode.INVALID_LOCATION;
import static com.example.demo.milemap.exception.MileMapErrorCode.MAILBOX_ALREADY_EXISTS;
import static com.example.demo.milemap.exception.MileMapErrorCode.SEASON_CLOSED;

import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.sigungu.SigunguCatalog;
import com.example.demo.sigungu.exception.SigunguException;
import com.example.demo.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MileMapService {

    private static final String ONE_PER_OWNER_INDEX = "maps_one_personal_per_owner";
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final MileMapRepository mileMaps;
    private final UserRepository users;
    private final SigunguCatalog sigungus;
    private final Clock clock;
    /** 오픈 시각을 바꿀 때만 있다. null이면 그해 12/25 00:00 KST. */
    private final Instant configuredOpensAt;

    /** opensAt은 시간대까지 적은 ISO 시각(예: 2026-12-29T00:00:00+09:00). 모양이 틀리면 엉뚱한 시각에 열리지 않게 앱이 뜨지 않는다. */
    public MileMapService(MileMapRepository mileMaps, UserRepository users, SigunguCatalog sigungus, Clock clock,
                          @Value("${app.map.opens-at:}") String opensAt) {
        this.mileMaps = mileMaps;
        this.users = users;
        this.sigungus = sigungus;
        this.clock = clock;
        this.configuredOpensAt = opensAt.isBlank() ? null : OffsetDateTime.parse(opensAt.strip()).toInstant();
    }

    /** manageToken은 원문이다. DB에는 해시만 들어가므로 이 반환값이 원문을 볼 수 있는 유일한 자리다. */
    public record Created(UUID milemapId, String name, String manageToken) {}

    /**
     * POST /api/milemaps. 12/1(KST)부터 오픈 시각 전까지만 열려 있고 사용자당 하나만 만든다.
     * 오픈 시각은 그해 12/25 00:00 KST이고, 행사처럼 다르게 열 서버는 MAP_OPENS_AT으로 바꾼다. 이미 만든 마일맵의 opens_at은 바뀌지 않는다.
     * 이미 있는지 먼저 보고, 동시에 두 번 와서 둘 다 통과해도 DB 고유 인덱스(maps_one_personal_per_owner)가 하나를 막는다.
     */
    @Transactional
    public Created create(Long userId, String name, String sigunguCode) {
        ZonedDateTime now = clock.instant().atZone(KST);
        // 오픈 시각부터는 편지를 쓸 수 없는 닫힌 마일맵이 되므로 만들게 하지 않는다. 기본은 12/1 00:00 ~ 12/24 23:59:59(KST)만 연다.
        Instant opensAt = configuredOpensAt != null ? configuredOpensAt
                : LocalDate.of(now.getYear(), Month.DECEMBER, 25).atStartOfDay(KST).toInstant();
        if (now.getMonth() != Month.DECEMBER || !now.toInstant().isBefore(opensAt)) throw new MileMapException(SEASON_CLOSED);
        try {
            sigungus.find(sigunguCode);
        } catch (SigunguException e) {
            throw new MileMapException(INVALID_LOCATION);
        }
        if (mileMaps.existsByOwnerIdAndKind(userId, MileMapKind.PERSONAL)) {
            throw new MileMapException(MAILBOX_ALREADY_EXISTS);
        }

        String rawToken = OpaqueTokens.generate();
        MileMap map = MileMap.create(users.getReferenceById(userId), MileMapKind.PERSONAL, name, sigunguCode,
                OpaqueTokens.hash(rawToken), opensAt, now.toInstant());
        try {
            mileMaps.saveAndFlush(map);
        } catch (DataIntegrityViolationException e) {
            if (!isDuplicateOwner(e)) throw e; // 다른 제약·데이터 오류를 「이미 있음」으로 가리지 않는다
            throw new MileMapException(MAILBOX_ALREADY_EXISTS);
        }
        return new Created(map.getPublicId(), map.getName(), rawToken);
    }

    private static boolean isDuplicateOwner(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof org.hibernate.exception.ConstraintViolationException c
                    && ONE_PER_OWNER_INDEX.equals(c.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
