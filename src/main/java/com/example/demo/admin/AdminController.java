package com.example.demo.admin;

import com.example.demo.admin.AdminService.LetterRow;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 관리자 화면(Thymeleaf). 인증은 AdminAuthInterceptor.
 * POST는 리다이렉트하지 않고 결과 화면을 바로 그린다. flash는 받은 서버의 메모리 세션에만 남아,
 * 서버가 2대면 리다이렉트가 다른 서버로 가서 새 관리 링크·안내 문구가 사라진다.
 */
@Controller
@RequestMapping(AdminController.PREFIX)
@RequiredArgsConstructor
public class AdminController {

    static final String PREFIX = "/api/admin";

    private final AdminService admin;

    @GetMapping
    public String home(@RequestParam(required = false) String q, @RequestParam(required = false) UUID map,
                       @RequestParam(required = false) Integer ownersPage, Model model) {
        model.addAttribute("q", q);
        model.addAttribute("maps", admin.searchMaps(q));
        model.addAttribute("found", admin.searchLetters(q));
        var summary = admin.summary();
        model.addAttribute("summary", summary);
        model.addAttribute("owners", admin.owners(ownersPage == null ? 0 : ownersPage, summary.owners()));
        model.addAttribute("ownersOpen", ownersPage != null); // 쪽을 넘기면 목록을 펼친 채로 보여 준다
        if (map != null) {
            List<LetterRow> all = admin.letters(map);
            model.addAttribute("selected", map);
            model.addAttribute("letters", all.stream().filter(l -> !l.deleted()).toList());
            model.addAttribute("trash", all.stream().filter(LetterRow::deleted).toList());
        }
        return "admin";
    }

    @PostMapping("/maps/{map}/letters/delete-by-nickname")
    public String trashByNickname(@PathVariable UUID map, @RequestParam String nickname, Model model) {
        int n = admin.trash(map, null, nickname);
        return done(map, model, n == 0
                ? "닉네임 「" + nickname.strip() + "」로 보낸 편지가 없습니다."
                : "닉네임 「" + nickname.strip() + "」 편지 " + n + "통을 휴지통으로 옮겼습니다. 휴지통에서 되돌릴 수 있습니다.");
    }

    @PostMapping("/maps/{map}/letters/{letterId}/delete")
    public String trash(@PathVariable UUID map, @PathVariable long letterId, Model model) {
        int n = admin.trash(map, letterId, null);
        return done(map, model, n == 1
                ? "편지 " + letterId + "번을 휴지통으로 옮겼습니다." : "편지 " + letterId + "번은 옮길 수 없습니다.");
    }

    @PostMapping("/maps/{map}/letters/{letterId}/restore")
    public String restore(@PathVariable UUID map, @PathVariable long letterId, Model model) {
        int n = admin.restore(map, letterId);
        return done(map, model, n == 1 ? "편지 " + letterId + "번을 되돌렸습니다." : "편지 " + letterId + "번은 되돌릴 수 없습니다. 휴지통에 없거나, 그 사람이 지운 뒤 이 마일섬에 새로 쓴 편지가 있습니다(한 사람 한 통).");
    }

    @PostMapping("/maps/{map}/manage-link")
    public String reissueManageLink(@PathVariable UUID map, Model model) {
        model.addAttribute("manageUrl", admin.reissueManageLink(map));
        return home(null, map, null, model);
    }

    private String done(UUID map, Model model, String message) {
        model.addAttribute("message", message);
        return home(null, map, null, model);
    }
}
