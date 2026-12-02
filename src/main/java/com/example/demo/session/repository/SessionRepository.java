package com.example.demo.session.repository;

import com.example.demo.session.domain.Session;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionRepository extends JpaRepository<Session, Long> {

    /** 쿠키의 원문 토큰은 저장하지 않으므로, 해시로만 찾는다. */
    Optional<Session> findByTokenHash(String tokenHash);
}
