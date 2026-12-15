package com.example.demo.milemap.controller;

import com.example.demo.global.auth.LoginUser;
import com.example.demo.milemap.domain.MileMapStatus;
import com.example.demo.milemap.service.MileMapViewService;
import com.example.demo.milemap.service.MileMapViewService.Pin;
import com.example.demo.milemap.service.MileMapViewService.View;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MileMapViewController {

    private final MileMapViewService viewService;
    private final String shareUrlPrefix;

    public MileMapViewController(MileMapViewService viewService,
                                 @Value("${app.share-link.url-prefix:https://milero.kr/c/}") String shareUrlPrefix) {
        this.viewService = viewService;
        this.shareUrlPrefix = shareUrlPrefix;
    }

    public record ViewResponse(UUID milemapId, String name, MileMapStatus status, int letterCount,
                               String ownerSigunguCode, List<Pin> pins, boolean isOwner, String shareUrl, int unlockScore) {}

    /**
     * 마일맵 보기. 로그인 없이도 보이고(친구), 쿠키가 주인 것이면 편지 번호와 공유 링크가 더 보인다.
     * 쿠키가 없거나 만료여도 401이 아니라 친구 화면. 사람마다 응답이 다르고 S3 주소가 짧게 유효해서 no-store.
     */
    @GetMapping("/api/milemaps/{milemapId}")
    public ResponseEntity<ViewResponse> view(@PathVariable String milemapId,
                                             @LoginUser(required = false) Long userId) {
        View v = viewService.view(milemapId, userId);
        String shareUrl = v.isOwner() ? shareUrlPrefix + v.milemapId() : null;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ViewResponse(v.milemapId(), v.name(), v.status(), v.letterCount(),
                        v.ownerSigunguCode(), v.pins(), v.isOwner(), shareUrl, v.unlockScore()));
    }
}
