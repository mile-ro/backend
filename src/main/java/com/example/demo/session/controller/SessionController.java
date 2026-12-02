package com.example.demo.session.controller;

import com.example.demo.session.service.SessionService;
import com.example.demo.session.service.SessionStart;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;
    private final SessionCookies sessionCookies;

    /**
     * 세션 만들기. 처음 온 사람이 A01·B03·C01·C03 버튼을 누른 직후, 본 API보다 먼저 부른다.
     * 요청·응답 본문 없음. 201 = 익명 사용자와 세션을 새로 만듦(Set-Cookie), 200 = 유효한 세션이 이미 있음.
     */
    @PostMapping
    public ResponseEntity<Void> start(HttpServletRequest request) {
        SessionStart result = sessionService.start(sessionCookies.read(request));
        if (!result.created()) {
            return ResponseEntity.ok().build();
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.SET_COOKIE, sessionCookies.create(result.issued()).toString())
                .build();
    }
}
