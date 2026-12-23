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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 관리자 화면(Thymeleaf). 인증은 AdminAuthInterceptor. */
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
    public String trashByNickname(@PathVariable UUID map, @RequestParam String nickname, RedirectAttributes ra) {
        int n = admin.trash(map, null, nickname);
        ra.addFlashAttribute("message", n == 0
                ? "닉네임 「" + nickname.strip() + "」로 보낸 편지가 없습니다."
                : "닉네임 「" + nickname.strip() + "」 편지 " + n + "통을 휴지통으로 옮겼습니다. 휴지통에서 되돌릴 수 있습니다.");
        return back(map, ra);
    }

    @PostMapping("/maps/{map}/letters/{letterId}/delete")
    public String trash(@PathVariable UUID map, @PathVariable long letterId, RedirectAttributes ra) {
        int n = admin.trash(map, letterId, null);
        ra.addFlashAttribute("message", n == 1
                ? "편지 " + letterId + "번을 휴지통으로 옮겼습니다." : "편지 " + letterId + "번은 옮길 수 없습니다.");
        return back(map, ra);
    }

    @PostMapping("/maps/{map}/letters/{letterId}/restore")
    public String restore(@PathVariable UUID map, @PathVariable long letterId, RedirectAttributes ra) {
        int n = admin.restore(map, letterId);
        ra.addFlashAttribute("message", n == 1 ? "편지 " + letterId + "번을 되돌렸습니다." : "편지 " + letterId + "번은 되돌릴 수 없습니다. 휴지통에 없거나, 그 사람이 지운 뒤 이 마일섬에 새로 쓴 편지가 있습니다(한 사람 한 통).");
        return back(map, ra);
    }

    @PostMapping("/maps/{map}/manage-link")
    public String reissueManageLink(@PathVariable UUID map, RedirectAttributes ra) {
        ra.addFlashAttribute("manageUrl", admin.reissueManageLink(map));
        return back(map, ra);
    }

    private static String back(UUID map, RedirectAttributes ra) {
        ra.addAttribute("map", map);
        return "redirect:" + PREFIX;
    }
}
