package com.example.demo.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.delivery.domain.Delivery;
import com.example.demo.delivery.repository.DeliveryRepository;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest(properties = "app.admin.password=pw")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminFlowTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    private static final String AUTH = "Basic " + Base64.getEncoder().encodeToString("admin:pw".getBytes(StandardCharsets.UTF_8));

    @Autowired MockMvcTester mvc;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired LetterRepository letters;
    @Autowired DeliveryRepository deliveries;
    @Autowired JdbcTemplate jdbc;

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM deliveries");
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    private MileMap map(User owner, String hash) {
        return mileMaps.save(MileMap.create(owner, MileMapKind.PERSONAL, "혜지", "11440", hash, NOW.plusSeconds(86_400), NOW));
    }

    private Letter sealed(MileMap map, String nickname) {
        Letter l = Letter.createMailbox(users.save(User.create(null, null, NOW)), nickname, map, null, "{\"v\":1,\"ct\":\"ENC\"}", NOW);
        l.saveDraft(null, null, "11110", NOW);
        l.sealMailbox(NOW);
        l = letters.save(l);
        deliveries.save(Delivery.create(l, map.getOwner(), "11440", NOW.plusSeconds(86_400), NOW));
        return l;
    }

    @Test
    void 비밀번호_없이는_못_들어오고_다른_사이트_POST는_막는다() {
        assertThat(mvc.get().uri("/api/admin").exchange()).hasStatus(401);
        assertThat(mvc.get().uri("/api/admin").header("Authorization", "Basic YWRtaW46d3Jvbmc=").exchange()).hasStatus(401);
        assertThat(mvc.get().uri("/api/admin").header("Authorization", AUTH).exchange()).hasStatus(200);

        MileMap m = map(users.save(User.create(null, null, NOW)), "a".repeat(64));
        sealed(m, "산타");
        assertThat(mvc.get().uri("/api/admin?map=" + m.getPublicId()).header("Authorization", AUTH).exchange())
                .hasStatus(200).bodyText().contains("산타", "https://milero.kr/c/" + m.getPublicId(), "마일섬 만든 사용자</span><b>1</b>");
        assertThat(mvc.post().uri("/api/admin/maps/{id}/letters/delete-by-nickname", m.getPublicId())
                .param("nickname", "산타").header("Authorization", AUTH)
                .header("Host", "milero.kr").header("Origin", "https://evil.example").exchange()).hasStatus(403);
        assertThat(letters.count()).isEqualTo(1);
    }

    private void post(String uri, Object... vars) {
        assertThat(mvc.post().uri(uri, vars).header("Authorization", AUTH)
                .header("Host", "milero.kr").header("Origin", "https://milero.kr").exchange()).hasStatus(302);
    }

    private boolean deleted(Letter l) {
        return jdbc.queryForObject("SELECT deleted FROM letters WHERE letter_id = ?", Boolean.class, l.getId());
    }

    @Test
    void 닉네임으로_지우면_soft_delete되어_안_보이고_되돌릴_수_있다() {
        MileMap m = map(users.save(User.create(null, null, NOW)), "a".repeat(64));
        MileMap other = map(users.save(User.create(null, null, NOW)), "b".repeat(64));
        Letter bad = sealed(m, "산타");
        Letter good = sealed(m, "루돌프");
        Letter elsewhere = sealed(other, "산타");

        assertThat(mvc.post().uri("/api/admin/maps/{id}/letters/delete-by-nickname", m.getPublicId())
                .param("nickname", " 산타 ").header("Authorization", AUTH)
                .header("Host", "milero.kr").header("Origin", "https://milero.kr").exchange()).hasStatus(302);

        // 행과 배송은 그대로, JPA 조회(편집·열람·지도)에서만 빠진다. 다른 마일섬의 같은 닉네임은 그대로
        assertThat(deleted(bad)).isTrue();
        assertThat(deleted(good)).isFalse();
        assertThat(deleted(elsewhere)).isFalse();
        assertThat(letters.findById(bad.getId())).isEmpty();
        assertThat(letters.stampOf(m.getId(), LetterStatus.SEALED).count()).isEqualTo(1);
        assertThat(deliveries.count()).isEqualTo(3);

        post("/api/admin/maps/{id}/letters/{lid}/restore", m.getPublicId(), bad.getId());
        assertThat(deleted(bad)).isFalse();
        assertThat(letters.findById(bad.getId())).isPresent();
        assertThat(letters.stampOf(m.getId(), LetterStatus.SEALED).count()).isEqualTo(2);
    }
}
