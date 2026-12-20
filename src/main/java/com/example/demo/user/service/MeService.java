package com.example.demo.user.service;

import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GET /api/me. 앱에 들어왔을 때 어느 화면으로 보낼지 정하는 데 필요한 것만 돌려준다.
 * 마일맵 내용(편지 수, 핀 등)은 「마일맵 보기」에서 받는다.
 */
@Service
@RequiredArgsConstructor
public class MeService {

    private final UserRepository userRepository;
    private final MileMapRepository mileMapRepository;

    /**
     * @param milemapId     내 마일맵(PERSONAL)의 공개 ID. 없으면 null
     * @param milemapName   내 마일맵 이름(「00님의 마일맵」의 00). 마일맵이 없으면 null
     * @param hasMailbox    내 마일맵이 있는지 (milemapId != null과 같다. 프론트 분기용으로 명세에 있는 칸)
     * @param draftLetterId 아직 null 고정. POST /api/letters가 쓰던 초안을 200으로 돌려주므로 여기서 따로 줄 필요가 있는지 확인 중
     * @param emailVerified 이메일 인증을 마쳤는지 (users.verified_at)
     */
    public record Me(UUID milemapId, String milemapName, boolean hasMailbox, Long draftLetterId, boolean emailVerified) {}

    @Transactional(readOnly = true)
    public Me me(Long userId) {
        // 세션은 users를 참조하므로 보통은 항상 있다. 그래도 없으면 처음 온 사람처럼 401로 다시 시작하게 한다
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new SessionException(SessionErrorCode.NO_SESSION));
        MileMap map = mileMapRepository.findByOwner_IdAndKind(userId, MileMapKind.PERSONAL).orElse(null);
        UUID milemapId = map == null ? null : map.getPublicId();
        String milemapName = map == null ? null : map.getName();
        return new Me(milemapId, milemapName, milemapId != null, null, user.getVerifiedAt() != null);
    }
}
