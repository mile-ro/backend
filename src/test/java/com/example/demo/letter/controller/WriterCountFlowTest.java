package com.example.demo.letter.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** 진짜 DB로 누구를 세는지, 쿠키 없이 열리는지 확인한다. 값이 1분 캐시되므로 이 클래스에서 API는 한 번만 부른다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WriterCountFlowTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    @Autowired MockMvcTester mvc;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired LetterRepository letters;
    @Autowired JdbcTemplate jdbc;

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    private User user() {
        return users.save(User.create(null, null, NOW));
    }

    private Letter write(User sender, MileMap map, boolean seal) {
        Letter letter = Letter.createMailbox(sender, "커비", map, null, "{\"v\":1,\"ct\":\"ENC\"}", NOW);
        letter.saveDraft(null, null, "11110", NOW);
        if (seal) letter.sealMailbox(NOW);
        return letters.save(letter);
    }

    @Test
    void 쿠키_없이_봉인한_사람만_중복_없이_세고_관리자가_지운_편지는_뺀다() {
        MileMap map = mileMaps.save(MileMap.create(user(), MileMapKind.PERSONAL, "혜지", "11440",
                "a".repeat(64), NOW.plusSeconds(86_400), NOW));
        User twice = user();
        write(twice, map, true);
        write(twice, map, true);
        Letter hidden = write(user(), map, true);
        jdbc.update("UPDATE letters SET hidden_at = now() WHERE letter_id = ?", hidden.getId());
        write(user(), map, false); // 초안만 쓴 사람
        Letter removed = write(user(), map, true); // 관리자가 휴지통으로 옮긴 편지만 쓴 사람
        jdbc.update("UPDATE letters SET deleted = true WHERE letter_id = ?", removed.getId());

        assertThat(mvc.get().uri("/api/stats/writers").exchange())
                .hasStatus(200).bodyJson().isStrictlyEqualTo("{\"count\":2}");
    }
}
