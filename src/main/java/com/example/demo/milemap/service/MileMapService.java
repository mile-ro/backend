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
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MileMapService {

    private static final String ONE_PER_OWNER_INDEX = "maps_one_personal_per_owner";
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final MileMapRepository mileMaps;
    private final UserRepository users;
    private final SigunguCatalog sigungus;
    private final Clock clock;

    /** manageToken은 원문이다. DB에는 해시만 들어가므로 이 반환값이 원문을 볼 수 있는 유일한 자리다. */
    public record Created(UUID milemapId, String name, String manageToken) {}

    /**
     * POST /api/milemaps. 12/1 ~ 12/24(KST)에만 열려 있고 사용자당 하나만 만든다. 오픈 시각은 그해 12/25 00:00 KST.
     * 이미 있는지 먼저 보고, 동시에 두 번 와서 둘 다 통과해도 DB 고유 인덱스(maps_one_personal_per_owner)가 하나를 막는다.
     */
    @Transactional
    public Created create(Long userId, String name, String sigunguCode) {
        ZonedDateTime now = clock.instant().atZone(KST);
        // 12/25 00:00부터는 편지를 쓸 수 없는 닫힌 마일맵이 되므로 만들게 하지 않는다. 12/1 00:00 ~ 12/24 23:59:59(KST)만 연다.
        var opensAt = LocalDate.of(now.getYear(), Month.DECEMBER, 25).atStartOfDay(KST).toInstant();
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
