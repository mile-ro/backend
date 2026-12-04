package com.example.demo.session.service;

import static com.example.demo.session.exception.SessionErrorCode.NO_SESSION;

import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.session.domain.Session;
import com.example.demo.session.exception.SessionException;
import com.example.demo.session.repository.SessionRepository;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 세션은 서버 메모리가 아니라 DB에 둔다 (Redis 없이, 서버를 2대로 늘려도 로그인이 유지되도록).
 */
@Service
@RequiredArgsConstructor
public class SessionService {

    /** 인앱 브라우저에서 다시 시작하는 불편을 줄이려고 길게 잡는다 (이슈 기준 60~90일). */
    public static final Duration SESSION_TTL = Duration.ofDays(90);

    private final UserRepository userRepository;
    private final SessionRepository sessionRepository;
    private final Clock clock;

    /**
     * POST /api/sessions. 쿠키 토큰이 유효하면 그 세션을 그대로 쓰고(200),
     * 없거나 무효면 익명 사용자와 세션을 새로 만든다(201).
     * 쿠키를 받은 뒤 다시 누르거나 새로고침해도 사용자가 늘어나지 않게 하려는 것.
     * 쿠키를 받기 전의 동시 요청은 구분할 수 없어 사용자가 여러 명 생길 수 있다 (프론트에서 중복 호출 방지).
     */
    @Transactional
    public SessionStart start(String rawTokenOrNull) {
        Instant now = clock.instant();
        Optional<Session> existing = findActive(rawTokenOrNull, now);
        if (existing.isPresent()) {
            return SessionStart.reused(existing.get().getUser().getId());
        }
        User user = userRepository.save(User.create(null, null, now));
        return SessionStart.created(issue(user, now));
    }

    /**
     * 쿠키 토큰으로 현재 사용자 번호를 찾는다. 다른 기능이 "지금 누구인지" 알 때 쓴다.
     * User 엔티티 대신 번호만 돌려준다: 트랜잭션 밖에서 지연 로딩 프록시를 건드려 터지는 일을 막고,
     * 필요한 쪽이 필요한 만큼만 다시 조회하게 한다.
     */
    @Transactional(readOnly = true)
    public Long authenticate(String rawToken) {
        return findActive(rawToken, clock.instant())
                .map(session -> session.getUser().getId())
                .orElseThrow(() -> new SessionException(NO_SESSION));
    }

    /**
     * 이미 있는 사용자에게 세션을 새로 준다(관리 링크로 되찾을 때). start()와 달리 새 사용자를 만들지 않는다.
     */
    @Transactional
    public IssuedSession issueFor(User user) {
        return issue(user, clock.instant());
    }

    /**
     * keepRawToken 세션만 남기고, 이 사용자의 아직 끊기지 않은 다른 세션을 모두 강제 종료한다. 끊은 개수를 돌려준다.
     * 관리 링크를 새로 받을 때 쓴다: 옛 링크로 다른 사람이 받아 간 세션까지 무효로 만든다.
     */
    @Transactional
    public int revokeOthers(Long userId, String keepRawToken) {
        // 남길 세션을 모르면 끊을 대상도 정할 수 없다. 해시 단계의 IllegalArgumentException(500) 대신 401로 끝낸다.
        if (keepRawToken == null || keepRawToken.isBlank()) {
            throw new SessionException(NO_SESSION);
        }
        Instant now = clock.instant();
        String keepHash = OpaqueTokens.hash(keepRawToken);
        List<Session> others = sessionRepository.findByUser_IdAndRevokedAtIsNull(userId).stream()
                .filter(session -> !session.getTokenHash().equals(keepHash))
                .toList();
        others.forEach(session -> session.revoke(now));
        return others.size();
    }

    private IssuedSession issue(User user, Instant now) {
        String rawToken = OpaqueTokens.generate();
        Instant expiresAt = now.plus(SESSION_TTL);
        sessionRepository.save(Session.create(user, OpaqueTokens.hash(rawToken), expiresAt, now));
        return new IssuedSession(user.getId(), rawToken, expiresAt);
    }

    /** 빈 토큰이면 DB를 조회하지 않는다. 없음·만료·강제 종료는 모두 "없음"으로 취급한다. */
    private Optional<Session> findActive(String rawToken, Instant now) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        return sessionRepository.findByTokenHash(OpaqueTokens.hash(rawToken))
                .filter(session -> session.isActive(now));
    }
}
