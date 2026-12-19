package com.example.demo.letter.controller;

import com.example.demo.global.auth.LoginUser;
import com.example.demo.letter.service.LetterOpenService;
import com.example.demo.letter.service.LetterService;
import com.example.demo.letter.service.LetterViewService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/letters")
@RequiredArgsConstructor
public class LetterController {

    private final LetterService letterService;
    private final LetterOpenService letterOpenService;
    private final LetterViewService letterViewService;

    public record CreateRequest(String milemapId, @Size(max = 30) String envelopeDesign,
                                JsonNode envelopeDecoration, @Size(max = 1000) String content) {}

    public record DraftResponse(Long letterId, String senderNickname) {}

    public record NicknameResponse(String senderNickname) {}

    public record SealResponse(String shareUrl) {}

    /** 편지 초안 만들기. 201 = 새로 만듦, 200 = 쓰던 초안을 돌려줌. */
    @PostMapping
    public ResponseEntity<DraftResponse> create(@LoginUser Long userId,
                                                @Valid @RequestBody(required = false) CreateRequest req) {
        CreateRequest r = req != null ? req : new CreateRequest(null, null, null, null);
        LetterService.Draft draft = letterService.createDraft(
                userId, r.milemapId(), r.envelopeDesign(), r.envelopeDecoration(), r.content());
        return ResponseEntity.status(draft.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(new DraftResponse(draft.letterId(), draft.senderNickname()));
    }

    /** 편지 하나 보기. 쓰던 편지 불러오기와 봉인 확인 요약. 본문과 S3 읽기 주소가 실리므로 no-store. */
    @GetMapping("/{letterId}")
    public ResponseEntity<LetterViewService.View> get(@LoginUser Long userId, @PathVariable Long letterId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(letterViewService.view(userId, letterId));
    }

    /** 편지 임시 저장. 보낸 칸만 바뀌고 응답은 204. */
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PatchMapping("/{letterId}")
    public ResponseEntity<Void> save(@LoginUser Long userId, @PathVariable Long letterId,
                                     @RequestBody(required = false) LetterService.Patch patch) {
        letterService.saveDraft(userId, letterId,
                patch != null ? patch : new LetterService.Patch(null, null, null, null, null, null));
        return ResponseEntity.noContent().build();
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    @DeleteMapping("/{letterId}/character-face")
    public ResponseEntity<Void> removeCharacterFace(@LoginUser Long userId, @PathVariable Long letterId) {
        letterService.removeCharacterFace(userId, letterId);
        return ResponseEntity.noContent().build();
    }

    /** 봉인. 크리스마스 편지는 공유 링크가 없어 shareUrl은 항상 null. */
    @PostMapping("/{letterId}/seal")
    public SealResponse seal(@LoginUser Long userId, @PathVariable Long letterId) {
        letterService.seal(userId, letterId);
        return new SealResponse(null);
    }

    /** 받은 편지 열기. 마일맵 주인만, 도착한 뒤에만. 다시 열어도 200. 본문과 S3 읽기 주소가 실리므로 no-store. */
    @PostMapping("/{letterId}/open")
    public ResponseEntity<LetterOpenService.Opened> open(@LoginUser Long userId, @PathVariable Long letterId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(letterOpenService.open(userId, letterId));
    }

    @PostMapping("/{letterId}/nickname")
    public NicknameResponse rerollNickname(@LoginUser Long userId, @PathVariable Long letterId) {
        return new NicknameResponse(letterService.rerollNickname(userId, letterId));
    }
}
