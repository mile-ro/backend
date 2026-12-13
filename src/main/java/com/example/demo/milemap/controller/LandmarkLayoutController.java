package com.example.demo.milemap.controller;

import com.example.demo.global.auth.LoginUser;
import com.example.demo.milemap.domain.LandmarkLayout;
import com.example.demo.milemap.service.LandmarkLayoutService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 장식 배치 API. 주인 전용이라 로그인(쿠키)이 필요하고, 응답은 사람마다 다르니 캐시하지 않는다.
 */
@RestController
@RequestMapping("/api/milemaps/{milemapId}/landmarks")
public class LandmarkLayoutController {

    private final LandmarkLayoutService layoutService;

    public LandmarkLayoutController(LandmarkLayoutService layoutService) {
        this.layoutService = layoutService;
    }

    /** 저장된 배치. 아직 없으면 빈 배치({"placements":{},"grown":[]}). */
    @GetMapping
    public ResponseEntity<LandmarkLayout> get(@LoginUser Long userId, @PathVariable String milemapId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(layoutService.get(milemapId, userId));
    }

    /** 배치 전체를 덮어쓴다. 200 + 저장된 값. */
    @PutMapping
    public ResponseEntity<LandmarkLayout> put(@LoginUser Long userId, @PathVariable String milemapId,
                                              @RequestBody LandmarkLayout body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(layoutService.save(milemapId, userId, body));
    }
}
