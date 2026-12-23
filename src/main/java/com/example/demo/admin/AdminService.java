package com.example.demo.admin;

import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.repository.MileMapRepository;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** 문의 대응용 관리자 기능: 마일맵·편지 조회, 편지 휴지통(soft delete)·복구, 관리 링크 재발급. */
@Slf4j
@Service
public class AdminService {

    private static final int PAGE = 100;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final MileMapRepository mileMaps;
    private final String shareUrlPrefix;
    private final String manageUrlPrefix;

    public AdminService(NamedParameterJdbcTemplate jdbc, TransactionTemplate tx, MileMapRepository mileMaps,
                        @Value("${app.share-link.url-prefix}") String shareUrlPrefix,
                        @Value("${app.manage-link.url-prefix}") String manageUrlPrefix) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.mileMaps = mileMaps;
        this.shareUrlPrefix = shareUrlPrefix;
        this.manageUrlPrefix = manageUrlPrefix;
    }

    /** 화면 시각. text는 「26년 12월 26일 14:30」, iso는 「3일 전」 보기로 바꿀 때 브라우저가 쓴다. */
    public record When(String iso, String text) {}

    public record MapRow(UUID publicId, String name, String kind, long ownerId, When opensAt, When createdAt,
                         long sealed, long drafts, long trashed, long duplicateSenders, String shareUrl) {}

    public record LetterRow(long letterId, long senderId, String nickname, String status, When sealedAt,
                            When createdAt, boolean deleted, When deletedAt, long sentBySameSender) {}

    public record Summary(long maps, long owners) {}

    public record OwnerRow(long userId, When joinedAt, long maps, String mapNames, long sealedLetters) {}

    public Summary summary() {
        return jdbc.queryForObject("SELECT count(*) AS maps, count(DISTINCT owner_user_id) AS owners FROM maps",
                new MapSqlParameterSource(), (rs, i) -> new Summary(rs.getLong("maps"), rs.getLong("owners")));
    }

    /** 마일맵을 만든 사용자 전부(최근 가입 순). 받은 편지는 봉인됐고 지우지 않은 것만 센다. */
    public List<OwnerRow> owners() { // ponytail: 상한 1000명. 넘으면 페이지 나누기
        return jdbc.query("""
                SELECT u.user_id, u.created_at, count(DISTINCT m.map_id) AS maps,
                       string_agg(DISTINCT m.name, ', ') AS names,
                       count(l.letter_id) FILTER (WHERE l.status = 'SEALED' AND NOT l.deleted) AS sealed
                FROM users u JOIN maps m ON m.owner_user_id = u.user_id
                LEFT JOIN letters l ON l.map_id = m.map_id
                GROUP BY u.user_id
                ORDER BY u.created_at DESC, u.user_id DESC
                LIMIT 1000
                """, new MapSqlParameterSource(), (rs, i) -> new OwnerRow(rs.getLong("user_id"),
                when(rs.getTimestamp("created_at")), rs.getLong("maps"), rs.getString("names"), rs.getLong("sealed")));
    }

    /** 이름 일부, 마일맵 ID(UUID), 공유 링크 전체 중 하나로 찾는다. 빈 검색어면 최근 마일맵. */
    public List<MapRow> searchMaps(String q) {
        String query = q == null ? "" : q.strip();
        if (query.startsWith(shareUrlPrefix)) query = query.substring(shareUrlPrefix.length());
        var p = new MapSqlParameterSource("q", query).addValue("like", "%" + query + "%").addValue("limit", PAGE);
        return jdbc.query("""
                SELECT m.public_id, m.name, m.kind, m.owner_user_id, m.opens_at, m.created_at,
                       count(l.letter_id) FILTER (WHERE l.status = 'SEALED' AND NOT l.deleted) AS sealed,
                       count(l.letter_id) FILTER (WHERE l.status = 'DRAFT' AND NOT l.deleted) AS drafts,
                       count(l.letter_id) FILTER (WHERE l.deleted) AS trashed,
                       (SELECT count(*) FROM (SELECT 1 FROM letters d
                               WHERE d.map_id = m.map_id AND d.status = 'SEALED' AND NOT d.deleted
                               GROUP BY d.sender_id HAVING count(*) > 1) x) AS dup
                FROM maps m LEFT JOIN letters l ON l.map_id = m.map_id
                WHERE :q = '' OR m.public_id::text = :q OR m.name ILIKE :like
                GROUP BY m.map_id
                ORDER BY m.created_at DESC
                LIMIT :limit
                """, p, (rs, i) -> {
            UUID id = rs.getObject("public_id", UUID.class);
            return new MapRow(id, rs.getString("name"), rs.getString("kind"), rs.getLong("owner_user_id"),
                    when(rs.getTimestamp("opens_at")), when(rs.getTimestamp("created_at")),
                    rs.getLong("sealed"), rs.getLong("drafts"), rs.getLong("trashed"), rs.getLong("dup"), shareUrlPrefix + id);
        });
    }

    /** 한 마일맵의 편지 전부(휴지통 포함). 본문(암호문)은 보지 않는다. 같은 사람이 보낸(지우지 않은) 편지 수를 같이 준다. */
    public List<LetterRow> letters(UUID publicId) {
        return jdbc.query("""
                SELECT l.letter_id, l.sender_id, l.sender_nickname, l.status, l.sealed_at, l.created_at, l.deleted, l.deleted_at,
                       count(*) FILTER (WHERE l.status = 'SEALED' AND NOT l.deleted)
                           OVER (PARTITION BY l.sender_id) AS same_sender
                FROM letters l JOIN maps m ON m.map_id = l.map_id
                WHERE m.public_id = :id
                ORDER BY l.sender_id, l.letter_id
                """, new MapSqlParameterSource("id", publicId), (rs, i) -> new LetterRow(
                rs.getLong("letter_id"), rs.getLong("sender_id"), rs.getString("sender_nickname"),
                rs.getString("status"), when(rs.getTimestamp("sealed_at")), when(rs.getTimestamp("created_at")),
                rs.getBoolean("deleted"), when(rs.getTimestamp("deleted_at")), rs.getLong("same_sender")));
    }

    /**
     * 휴지통으로 옮긴다(soft delete, deleted = true). 행은 그대로 두고 지도·편지 수·열람·편집에서만 빠진다.
     * 지우는 쿼리는 두지 않는다: 잘못 지워도 언제든 되돌릴 수 있게.
     * nickname이 null이면 letterId 한 통, 아니면 그 닉네임 전부. 옮긴 수를 돌려준다.
     */
    public int trash(UUID publicId, Long letterId, String nickname) {
        var p = new MapSqlParameterSource("id", publicId).addValue("lid", letterId)
                .addValue("nick", nickname == null ? null : nickname.strip());
        int n = jdbc.update("""
                UPDATE letters l SET deleted = true, deleted_at = now()
                FROM maps m
                WHERE m.map_id = l.map_id AND m.public_id = :id AND NOT l.deleted
                  AND (CAST(:nick AS text) IS NULL AND l.letter_id = CAST(:lid AS bigint) OR l.sender_nickname = CAST(:nick AS text))
                """, p);
        log.info("관리자 편지 휴지통 milemapId={} letterId={} nickname={} count={}", publicId, letterId, nickname, n);
        return n;
    }

    /** 휴지통에서 되돌린다. 지도·편지 수에 다시 나온다. */
    public int restore(UUID publicId, long letterId) {
        int n = jdbc.update("""
                UPDATE letters l SET deleted = false, deleted_at = NULL
                FROM maps m
                WHERE m.map_id = l.map_id AND m.public_id = :id AND l.letter_id = :lid AND l.deleted
                  -- 쓰는 중인 초안은 마일맵당 하나라서, 그 사이 새 초안을 만들었으면 되돌리지 않는다(고유 인덱스 위반 방지)
                  AND NOT (l.status = 'DRAFT' AND EXISTS (SELECT 1 FROM letters o WHERE o.sender_id = l.sender_id
                           AND o.map_id = l.map_id AND o.status = 'DRAFT' AND NOT o.deleted))
                """, new MapSqlParameterSource("id", publicId).addValue("lid", letterId));
        log.info("관리자 편지 복구 milemapId={} letterId={} count={}", publicId, letterId, n);
        return n;
    }

    /**
     * 관리 링크 원문은 해시로만 저장돼서 다시 보여 줄 수 없다. 새로 만들어 돌려주고 옛 링크는 바로 무효가 된다.
     * 주인 세션은 끊지 않는다(링크를 잃어 문의한 주인이 지금 쓰던 화면은 그대로 둔다).
     */
    public String reissueManageLink(UUID publicId) {
        String raw = OpaqueTokens.generate();
        tx.executeWithoutResult(s -> {
            MileMap map = mileMaps.findByPublicId(publicId).orElseThrow(() -> new IllegalArgumentException("없는 마일맵"));
            map.changeManageTokenHash(OpaqueTokens.hash(raw));
        });
        log.info("관리자 관리 링크 재발급 milemapId={}", publicId);
        return manageUrlPrefix + raw;
    }

    private static final DateTimeFormatter KST = DateTimeFormatter.ofPattern("yy년 M월 d일 HH:mm").withZone(ZoneId.of("Asia/Seoul"));

    private static When when(Timestamp t) {
        return t == null ? null : new When(t.toInstant().toString(), KST.format(t.toInstant()));
    }
}
