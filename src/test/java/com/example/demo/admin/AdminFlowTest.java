package com.example.demo.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.delivery.domain.Delivery;
import com.example.demo.delivery.repository.DeliveryRepository;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.session.service.SessionService;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
    @Autowired AdminService admin;
    @Autowired SessionService sessions;
    @Autowired PlatformTransactionManager txManager;
    @MockitoBean LetterDataCipher cipher; // 테스트 편지 본문은 가짜 암호문이라 편지 보기에서 KMS 대신 쓴다

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM deliveries");
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM sessions");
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

        // 주소 변형(;x 경로 매개변수)으로 인증을 건너뛰지 못한다
        assertThat(mvc.get().uri("/api/admin;x").exchange()).hasStatus(401);
        assertThat(mvc.post().uri("/api/admin;x/maps/{id}/letters/delete-by-nickname", m.getPublicId())
                .param("nickname", "산타").exchange()).hasStatus(401);
        assertThat(mvc.post().uri("/api/admin/maps;x/{id}/letters/delete-by-nickname", m.getPublicId())
                .param("nickname", "산타").exchange()).hasStatus(401);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM letters WHERE deleted", Long.class)).isZero();
    }

    private void post(String uri, Object... vars) {
        assertThat(mvc.post().uri(uri, vars).header("Authorization", AUTH)
                .header("Host", "milero.kr").header("Origin", "https://milero.kr").exchange()).hasStatus(200);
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
                .header("Host", "milero.kr").header("Origin", "https://milero.kr").exchange())
                .hasStatus(200).bodyText().contains("닉네임 「산타」 편지 1통을 휴지통으로 옮겼습니다"); // 리다이렉트·세션 없이 바로 보인다

        // 행과 배송은 그대로, JPA 조회(편집·열람·지도)에서만 빠진다. 다른 마일섬의 같은 닉네임은 그대로
        assertThat(deleted(bad)).isTrue();
        assertThat(deleted(good)).isFalse();
        assertThat(deleted(elsewhere)).isFalse();
        assertThat(letters.findById(bad.getId())).isEmpty();
        assertThat(letters.stampOf(m.getId(), LetterStatus.SEALED).count()).isEqualTo(1);
        assertThat(deliveries.count()).isEqualTo(3);
        // 사용자가 받는 응답에서도 빠진다: 공개 마일섬 보기(편지 수·핀), 쓴 사람의 편지 보기
        assertThat(mvc.get().uri("/api/milemaps/{id}", m.getPublicId()).exchange()).hasStatus(200).bodyJson()
                .satisfies(j -> assertThat(j).extractingPath("$.letterCount").isEqualTo(1))
                .satisfies(j -> assertThat(j).extractingPath("$.pins[*].senderNickname").asArray().containsExactly("루돌프"));
        Cookie writer = new Cookie(SessionCookies.NAME, sessions.issueFor(bad.getSender()).rawToken());
        assertThat(mvc.get().uri("/api/letters/{id}", bad.getId()).cookie(writer).exchange()).hasStatus(404);

        // 닉네임으로 찾으면 두 마일섬의 「산타」가 모두 나온다(지운 편지 포함)
        assertThat(mvc.get().uri("/api/admin?q=산").header("Authorization", AUTH).exchange())
                .hasStatus(200).bodyText().contains("휴지통", "/api/admin?q=" + bad.getSender().getId());

        post("/api/admin/maps/{id}/letters/{lid}/restore", m.getPublicId(), bad.getId());
        assertThat(deleted(bad)).isFalse();
        assertThat(letters.findById(bad.getId())).isPresent();
        when(cipher.decrypt(anyString())).thenReturn("{\"content\":\"메리 크리스마스\"}");
        assertThat(mvc.get().uri("/api/letters/{id}", bad.getId()).cookie(writer).exchange()).hasStatus(200);
        assertThat(letters.stampOf(m.getId(), LetterStatus.SEALED).count()).isEqualTo(2);
    }

    @Test
    void 지운_뒤_같은_사람이_새로_보냈으면_지운_편지는_되돌리지_않는다() {
        MileMap m = map(users.save(User.create(null, null, NOW)), "a".repeat(64));
        Letter first = sealed(m, "산타");
        post("/api/admin/maps/{id}/letters/{lid}/delete", m.getPublicId(), first.getId());

        Letter again = Letter.createMailbox(first.getSender(), "산타2", m, null, "{\"v\":1,\"ct\":\"ENC\"}", NOW);
        again.saveDraft(null, null, "11110", NOW);
        again.sealMailbox(NOW);
        letters.save(again);

        post("/api/admin/maps/{id}/letters/{lid}/restore", m.getPublicId(), first.getId());
        assertThat(deleted(first)).isTrue(); // 되돌리면 한 사람이 두 통이 된다
    }

    @Test
    void 마일섬_만든_사용자는_100명씩_쪽을_나눠_모두_볼_수_있다() {
        User oldest = null;
        for (int i = 0; i < AdminService.OWNERS_PAGE + 1; i++) {
            User u = users.save(User.create(null, null, NOW.plusSeconds(i)));
            if (i == 0) oldest = u;
            mileMaps.save(MileMap.create(u, MileMapKind.PERSONAL, "섬" + i, "11440", String.format("%064x", i),
                    NOW.plusSeconds(86_400), NOW.plusSeconds(i))); // 마일섬 목록(최근 100개)에는 가장 오래된 섬이 안 나오게
        }
        String oldestCell = "<td class=\"mono\">" + oldest.getId() + "</td>";

        assertThat(mvc.get().uri("/api/admin").header("Authorization", AUTH).exchange())
                .hasStatus(200).bodyText().contains("1 / 2쪽").doesNotContain(oldestCell);
        assertThat(mvc.get().uri("/api/admin?ownersPage=1").header("Authorization", AUTH).exchange())
                .hasStatus(200).bodyText().contains("2 / 2쪽", oldestCell, "섬0");
        assertThat(mvc.get().uri("/api/admin?ownersPage=99").header("Authorization", AUTH).exchange())
                .hasStatus(200).bodyText().contains("2 / 2쪽", oldestCell); // 범위를 넘으면 마지막 쪽
    }

    @Test
    void 관리_링크를_새로_만들면_새_링크로만_주인_세션을_받는다() throws Exception {
        MileMap m = map(users.save(User.create(null, null, NOW)), OpaqueTokens.hash("old-token"));
        assertThat(recover("old-token")).hasStatus2xxSuccessful();

        var result = mvc.post().uri("/api/admin/maps/{id}/manage-link", m.getPublicId()).header("Authorization", AUTH)
                .header("Host", "milero.kr").header("Origin", "https://milero.kr").exchange();
        // 서버가 2대여도 보이게 세션(flash) 없이 POST 응답 화면에 바로 싣는다
        assertThat(result).hasStatus(200);
        assertThat(result.getMvcResult().getRequest().getSession(false)).isNull();
        var found = java.util.regex.Pattern.compile("<code>(https://milero\\.kr/m/[^<]+)</code>")
                .matcher(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(found.find()).as("응답 화면에 새 관리 링크").isTrue();
        String url = found.group(1);

        assertThat(recover("old-token")).hasStatus(404); // 예전 링크는 바로 못 쓴다
        assertThat(recover(url.substring("https://milero.kr/m/".length()))).hasStatus2xxSuccessful()
                .bodyJson().extractingPath("$.milemapId").isEqualTo(m.getPublicId().toString());
    }

    private org.springframework.test.web.servlet.assertj.MvcTestResult recover(String token) {
        return mvc.post().uri("/api/milemaps/sessions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\"}").exchange();
    }

    @Test
    void 검색어의_퍼센트와_밑줄은_글자_그대로_찾는다() {
        MileMap m = map(users.save(User.create(null, null, NOW)), "a".repeat(64));
        sealed(m, "산_타");
        sealed(m, "산타");
        sealed(m, "백%할인");

        assertThat(admin.searchLetters("_")).extracting(AdminService.FoundLetter::nickname).containsExactly("산_타");
        assertThat(admin.searchLetters("%")).extracting(AdminService.FoundLetter::nickname).containsExactly("백%할인");
        assertThat(admin.searchLetters("산타")).extracting(AdminService.FoundLetter::nickname).containsExactly("산타");
    }

    @Test
    void 사용자_번호로_찾으면_그_사람_편지가_닉네임에_숫자가_든_최근_편지보다_먼저_나온다() {
        MileMap m = map(users.save(User.create(null, null, NOW)), "a".repeat(64));
        Letter old = sealed(m, "루돌프");
        String num = String.valueOf(old.getSender().getId());
        // 더 최근에 쓴, 닉네임에 그 번호가 들어간 다른 사람 편지 100통
        jdbc.update("""
                INSERT INTO letters (sender_id, sender_nickname, letter_data, departure_sigungu_code, status, sealed_at, type, map_id, created_at, updated_at)
                SELECT ?, '닉' || ? || '_' || g, letter_data, departure_sigungu_code, 'SEALED', now(), type, map_id, now(), now()
                FROM letters, generate_series(1, 100) g WHERE letter_id = ?""",
                m.getOwner().getId(), num, old.getId());

        assertThat(admin.searchLetters(num)).hasSize(100).first()
                .satisfies(f -> assertThat(f.letterId()).isEqualTo(old.getId()));
    }

    @Test
    void 봉인과_동시에_되돌리면_기다렸다가_한_사람_한_통을_지킨다() throws Exception {
        MileMap m = map(users.save(User.create(null, null, NOW)), "a".repeat(64));
        Letter first = sealed(m, "산타");
        admin.trash(m.getPublicId(), first.getId(), null);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // 같은 사람의 봉인: 같은 잠금을 잡고 새 봉인 편지를 만든다(LetterService.seal을 흉내)
            Future<?> sealing = pool.submit(() -> new TransactionTemplate(txManager).executeWithoutResult(s -> {
                letters.lockOneLetter(first.getSender().getId(), m.getId());
                locked.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                jdbc.update("""
                        INSERT INTO letters (sender_id, sender_nickname, letter_data, departure_sigungu_code, status, sealed_at, type, map_id, created_at, updated_at)
                        SELECT sender_id, '산타2', letter_data, departure_sigungu_code, 'SEALED', now(), type, map_id, now(), now()
                        FROM letters WHERE letter_id = ?""", first.getId());
            }));
            assertThat(locked.await(5, java.util.concurrent.TimeUnit.SECONDS)).as("선행 작업이 잠금을 잡았다").isTrue();
            Future<Integer> restoring = pool.submit(() -> admin.restore(m.getPublicId(), first.getId()));
            awaitAdvisoryLockWaiter();
            assertThat(restoring.isDone()).as("되돌리기는 봉인이 끝날 때까지 기다린다").isFalse();

            release.countDown();
            sealing.get(5, TimeUnit.SECONDS);
            assertThat(restoring.get(5, TimeUnit.SECONDS)).isZero();
            assertThat(deleted(first)).isTrue();
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void 편지를_읽은_뒤_관리자가_지워도_그_편지의_저장이_삭제를_되돌리지_않는다() {
        MileMap m = map(users.save(User.create(null, null, NOW)), "a".repeat(64));
        Letter l = sealed(m, "산타");
        TransactionTemplate requiresNew = new TransactionTemplate(txManager);
        requiresNew.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);

        // 받는 사람이 처음 여는 요청(LetterOpenService.open)과 같은 순서: 읽기 → (관리자 삭제 커밋) → 열린 시각 저장
        new TransactionTemplate(txManager).executeWithoutResult(s -> {
            Letter opening = letters.findById(l.getId()).orElseThrow(); // deleted = false로 읽힘
            requiresNew.executeWithoutResult(t -> admin.trash(m.getPublicId(), l.getId(), null));
            opening.markFirstOpened(NOW);
        });

        assertThat(jdbc.queryForObject("SELECT first_opened_at IS NOT NULL FROM letters WHERE letter_id = ?", Boolean.class, l.getId()))
                .as("열기 저장은 실제로 일어났다").isTrue();
        assertThat(deleted(l)).as("그래도 삭제는 그대로").isTrue();
    }

    /** 다른 세션이 advisory lock을 기다리는 중인지 DB에서 확인한다(시간 대기 대신 실제 경합을 본다). */
    private void awaitAdvisoryLockWaiter() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            Long waiting = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity "
                    + "WHERE wait_event_type = 'Lock' AND wait_event = 'advisory'", Long.class);
            if (waiting > 0) return;
            Thread.sleep(50);
        }
        throw new AssertionError("5초 안에 advisory lock을 기다리는 세션이 없다");
    }
}
