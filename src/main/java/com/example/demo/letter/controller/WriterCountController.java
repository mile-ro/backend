package com.example.demo.letter.controller;

import com.example.demo.letter.service.WriterCountService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class WriterCountController {

    private final WriterCountService writerCountService;

    public record WriterCountResponse(long count) {}

    /** 스토리 카드에 보여 줄 전체 작성자 수. 숫자 하나뿐이라 세션 없이 누구나 볼 수 있다. */
    @GetMapping("/api/stats/writers")
    public WriterCountResponse writers() {
        return new WriterCountResponse(writerCountService.count());
    }
}
