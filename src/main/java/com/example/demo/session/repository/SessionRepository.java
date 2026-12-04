package com.example.demo.session.repository;

import com.example.demo.session.domain.Session;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionRepository extends JpaRepository<Session, Long> {

    /** 쿠키의 원문 토큰은 저장하지 않으므로, 해시로만 찾는다. */
    Optional<Session> findByTokenHash(String tokenHash);

    /** 아직 강제 종료되지 않은 이 사용자의 세션들 (관리 링크를 새로 받을 때 끊을 대상). */
    List<Session> findByUser_IdAndRevokedAtIsNull(Long userId);
}
