package com.example.demo.user.controller;

import com.example.demo.global.auth.LoginUser;
import com.example.demo.user.service.MeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class MeController {

    private final MeService meService;

    /**
     * 내 상태 보기. 세션이 없으면 401 NO_SESSION(처음 온 사람이라는 신호).
     * 사람마다 다른 응답이라 브라우저·중간 캐시에 남지 않게 no-store.
     */
    @GetMapping
    public ResponseEntity<MeService.Me> me(@LoginUser Long userId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(meService.me(userId));
    }
}
