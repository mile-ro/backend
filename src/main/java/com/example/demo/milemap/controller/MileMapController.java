package com.example.demo.milemap.controller;

import com.example.demo.global.auth.LoginUser;
import com.example.demo.milemap.service.MileMapService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/milemaps")
public class MileMapController {

    private final MileMapService mileMapService;
    private final String shareUrlPrefix;
    private final String manageUrlPrefix;

    public MileMapController(MileMapService mileMapService,
                             @Value("${app.share-link.url-prefix}") String shareUrlPrefix,
                             @Value("${app.manage-link.url-prefix}") String manageUrlPrefix) {
        this.mileMapService = mileMapService;
        this.shareUrlPrefix = shareUrlPrefix;
        this.manageUrlPrefix = manageUrlPrefix;
    }

    public record CreateRequest(@NotBlank @Size(max = 20) String name, @NotBlank String sigunguCode) {}

    public record CreateResponse(UUID milemapId, String name, String shareUrl, String manageUrl,
                                 String status, int letterCount) {}

    /** 마일맵 만들기. 응답에 관리 토큰 원문이 실리므로 캐시하지 않는다(no-store). */
    @PostMapping
    public ResponseEntity<CreateResponse> create(@LoginUser Long userId, @Valid @RequestBody CreateRequest req) {
        MileMapService.Created c = mileMapService.create(userId, req.name(), req.sigunguCode());
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(new CreateResponse(c.milemapId(), c.name(), shareUrlPrefix + c.milemapId(),
                        manageUrlPrefix + c.manageToken(), "COLLECTING", 0));
    }
}
