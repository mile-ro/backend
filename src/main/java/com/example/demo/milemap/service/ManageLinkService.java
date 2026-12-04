package com.example.demo.milemap.service;

import static com.example.demo.milemap.exception.MileMapErrorCode.INVALID_MANAGE_TOKEN;
import static com.example.demo.milemap.exception.MileMapErrorCode.MAILBOX_NOT_FOUND;
import static com.example.demo.milemap.exception.MileMapErrorCode.NOT_MAILBOX_OWNER;

import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.session.service.SessionService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리 링크: 쿠키를 잃은 마일맵 주인이 자기 마일맵을 되찾는 방법.
 * 인스타 인앱은 앱을 끄면 쿠키가 사라져서, 주인이 카톡 등에 저장해 둔 링크로 다시 들어온다.
 */
@Service
@RequiredArgsConstructor
public class ManageLinkService {

    private final MileMapRepository mileMapRepository;
    private final SessionService sessionService;

    /**
     * POST /api/milemaps/sessions. 관리 토큰이 맞으면 마일맵 주인에게 세션을 새로 준다.
     * 새 사용자를 만들지 않는다(그래야 내 마일맵과 편지가 그대로 내 것으로 보인다).
     * 없는 토큰과 새로 받아서 무효가 된 옛 토큰은 같은 에러로 답한다(어느 쪽인지 알려 주면 토큰을 떠볼 수 있다).
     */
    @Transactional
    public RecoveredSession recover(String rawManageToken) {
        if (rawManageToken == null || rawManageToken.isBlank()) {
            throw new MileMapException(INVALID_MANAGE_TOKEN);
        }
        MileMap map = mileMapRepository.findByManageTokenHash(OpaqueTokens.hash(rawManageToken))
                .orElseThrow(() -> new MileMapException(INVALID_MANAGE_TOKEN));
        return new RecoveredSession(map.getPublicId(), sessionService.issueFor(map.getOwner()));
    }

    /**
     * POST /api/milemaps/{milemapId}/manage-link. 새 관리 토큰 원문을 돌려준다(원문은 이 응답에서만 나간다).
     * 해시를 덮어써서 옛 링크는 바로 못 쓰게 된다.
     * 링크가 새어 다른 사람이 이미 세션을 받아 갔을 수 있어서, 지금 브라우저의 세션만 남기고 주인의 다른 세션은 끊는다.
     */
    @Transactional
    public String reissue(UUID milemapId, Long userId, String currentRawSessionToken) {
        MileMap map = mileMapRepository.findByPublicId(milemapId)
                .orElseThrow(() -> new MileMapException(MAILBOX_NOT_FOUND));
        if (!map.getOwner().getId().equals(userId)) {
            throw new MileMapException(NOT_MAILBOX_OWNER);
        }
        String rawToken = OpaqueTokens.generate();
        map.changeManageTokenHash(OpaqueTokens.hash(rawToken));
        sessionService.revokeOthers(userId, currentRawSessionToken);
        return rawToken;
    }
}
