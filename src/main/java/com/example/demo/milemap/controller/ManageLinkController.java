package com.example.demo.milemap.controller;

import static com.example.demo.milemap.exception.MileMapErrorCode.MAILBOX_NOT_FOUND;

import com.example.demo.global.auth.LoginUser;
import com.example.demo.milemap.exception.MileMapException;
import com.example.demo.milemap.service.ManageLinkService;
import com.example.demo.milemap.service.RecoveredSession;
import com.example.demo.session.controller.SessionCookies;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리 링크 API. 응답에 세션 쿠키나 관리 토큰 원문이 실리므로 캐시하지 않는다(no-store).
 */
@RestController
@RequestMapping("/api/milemaps")
public class ManageLinkController {

    private final ManageLinkService manageLinkService;
    private final SessionCookies sessionCookies;
    private final String manageUrlPrefix;

    public ManageLinkController(ManageLinkService manageLinkService, SessionCookies sessionCookies,
                                @Value("${app.manage-link.url-prefix}") String manageUrlPrefix) {
        this.manageLinkService = manageLinkService;
        this.sessionCookies = sessionCookies;
        this.manageUrlPrefix = manageUrlPrefix;
    }

    /** 토큰은 URL이 아니라 본문으로 받는다(서버·프록시 접속 기록에 남지 않게). 비었으면 400. */
    public record RecoverRequest(@NotBlank String token) {}

    public record RecoverResponse(UUID milemapId) {}

    public record ManageLinkResponse(String manageUrl) {}

    /**
     * 관리 링크로 주인 세션 받기. 200 + Set-Cookie(주인 세션).
     * 이미 다른(익명) 세션 쿠키가 있어도 주인 세션으로 덮어쓴다. 쓰다 만 익명 세션은 기간이 지나면 저절로 끝난다.
     */
    @PostMapping("/sessions")
    public ResponseEntity<RecoverResponse> recover(@Valid @RequestBody RecoverRequest req) {
        RecoveredSession recovered = manageLinkService.recover(req.token());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, sessionCookies.create(recovered.issued()).toString())
                .body(new RecoverResponse(recovered.milemapId()));
    }

    /**
     * 관리 링크 새로 받기. 201 + 새 링크. 옛 링크는 바로 무효, 지금 브라우저를 뺀 주인의 다른 세션도 끊긴다.
     * milemapId가 UUID 모양이 아니어도 없는 마일맵과 같게 404로 답한다(편지 API와 같은 규칙).
     */
    @PostMapping("/{milemapId}/manage-link")
    public ResponseEntity<ManageLinkResponse> reissue(@LoginUser Long userId, @PathVariable String milemapId,
                                                      HttpServletRequest request) {
        String rawToken = manageLinkService.reissue(parse(milemapId), userId, sessionCookies.read(request));
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(new ManageLinkResponse(manageUrlPrefix + rawToken));
    }

    private static UUID parse(String milemapId) {
        try {
            return UUID.fromString(milemapId);
        } catch (IllegalArgumentException e) {
            throw new MileMapException(MAILBOX_NOT_FOUND);
        }
    }
}
