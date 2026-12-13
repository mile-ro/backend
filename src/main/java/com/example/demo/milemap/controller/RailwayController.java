package com.example.demo.milemap.controller;

import com.example.demo.global.auth.LoginUser;
import com.example.demo.milemap.domain.Railway;
import com.example.demo.milemap.service.RailwayService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 기찻길 API. 주인 전용이라 로그인(쿠키)이 필요하고, 응답은 사람마다 다르니 캐시하지 않는다. */
@RestController
@RequestMapping("/api/milemaps/{milemapId}/railway")
public class RailwayController {

    private final RailwayService railwayService;

    public RailwayController(RailwayService railwayService) {
        this.railwayService = railwayService;
    }

    /** 저장된 기찻길. 아직 없으면 빈 경로({"points":[]}). */
    @GetMapping
    public ResponseEntity<Railway> get(@LoginUser Long userId, @PathVariable String milemapId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(railwayService.get(milemapId, userId));
    }

    /** 경로 전체를 덮어쓴다. 200 + 저장된 값. */
    @PutMapping
    public ResponseEntity<Railway> put(@LoginUser Long userId, @PathVariable String milemapId,
                                       @RequestBody Railway body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(railwayService.save(milemapId, userId, body));
    }
}
