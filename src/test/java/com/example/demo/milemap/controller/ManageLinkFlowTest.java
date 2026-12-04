package com.example.demo.milemap.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.global.token.OpaqueTokens;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 진짜 DB로 혜지 시나리오를 처음부터 끝까지 돌린다.
 * 관리 링크로 되찾기 → 다른 기기에서도 되찾기 → 링크 새로 받기 → 옛 링크·다른 기기 세션은 막히고 새 링크와 지금 세션은 산다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ManageLinkFlowTest {

    private static final String FIRST_TOKEN = "first-manage-token";
    private static final String PREFIX = "https://milero.kr/m/";

    @Autowired MockMvcTester mvc;
    @Autowired UserRepository users;
    @Autowired MileMapRepository mileMaps;
    @Autowired JdbcTemplate jdbc;

    private String mapId;

    @BeforeEach
    void setUp() {
        Instant now = Instant.now();
        User owner = users.save(User.create(null, null, now));
        mapId = mileMaps.save(MileMap.create(owner, MileMapKind.PERSONAL, "혜지", "11440",
                OpaqueTokens.hash(FIRST_TOKEN), now.plusSeconds(86_400), now)).getPublicId().toString();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM sessions");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    private MvcTestResult recover(String token) {
        return mvc.post().uri("/api/milemaps/sessions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\"}").exchange();
    }

    private MvcTestResult reissue(String sessionToken) {
        return mvc.post().uri("/api/milemaps/" + mapId + "/manage-link")
                .cookie(new Cookie(SessionCookies.NAME, sessionToken)).exchange();
    }

    private static String sessionOf(MvcTestResult result) {
        Cookie cookie = result.getResponse().getCookie(SessionCookies.NAME);
        assertThat(cookie).isNotNull();
        return cookie.getValue();
    }

    private String manageTokenOf(MvcTestResult result) throws Exception {
        String url = JsonPath.read(result.getResponse().getContentAsString(), "$.manageUrl");
        assertThat(url).startsWith(PREFIX);
        return url.substring(PREFIX.length());
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    @Test
    void 혜지가_링크로_되찾고_새로_받으면_옛_링크와_다른_기기는_막힌다() throws Exception {
        // 1. 폰(인스타 인앱)에서 쿠키를 잃은 혜지가 관리 링크로 들어온다
        MvcTestResult phone = recover(FIRST_TOKEN);
        assertThat(phone).hasStatus(200).bodyJson().extractingPath("$.milemapId").isEqualTo(mapId);
        String phoneSession = sessionOf(phone);
        assertThat(count("users")).as("되찾기는 새 사용자를 만들지 않는다").isEqualTo(1);

        // 2. 같은 링크로 노트북에서도 들어온다 (링크가 새었다면 남일 수도 있다)
        String laptopSession = sessionOf(recover(FIRST_TOKEN));
        assertThat(laptopSession).isNotEqualTo(phoneSession);

        // 3. 폰에서 링크를 새로 받는다
        MvcTestResult reissued = reissue(phoneSession);
        assertThat(reissued).hasStatus(201);
        String newToken = manageTokenOf(reissued);
        assertThat(newToken).isNotEqualTo(FIRST_TOKEN);
        assertThat(jdbc.queryForObject("SELECT manage_token_hash FROM maps", String.class))
                .as("DB에는 원문이 아니라 해시만").isEqualTo(OpaqueTokens.hash(newToken));

        // 4. 옛 링크는 404, 새 링크는 된다
        assertThat(recover(FIRST_TOKEN)).hasStatus(404).bodyJson().extractingPath("$.code").isEqualTo("INVALID_MANAGE_TOKEN");
        assertThat(recover(newToken)).hasStatus(200);

        // 5. 노트북 세션은 끊겼고, 폰 세션은 그대로 쓸 수 있다
        assertThat(reissue(laptopSession)).hasStatus(401);
        assertThat(reissue(phoneSession)).hasStatus(201);
        assertThat(count("users")).isEqualTo(1);
    }

    @Test
    void 친구가_자기_세션으로_혜지_링크를_새로_받으려_하면_403이고_혜지_링크는_그대로다() {
        String friendSession = sessionOf(mvc.post().uri("/api/sessions").exchange());

        assertThat(reissue(friendSession)).hasStatus(403).bodyJson().extractingPath("$.code").isEqualTo("NOT_MAILBOX_OWNER");
        assertThat(recover(FIRST_TOKEN)).as("실패한 요청은 링크를 바꾸지 않는다").hasStatus(200);
    }

    @Test
    void 없는_마일맵이면_404() {
        String phoneSession = sessionOf(recover(FIRST_TOKEN));

        assertThat(mvc.post().uri("/api/milemaps/00000000-0000-4000-8000-000000000000/manage-link")
                .cookie(new Cookie(SessionCookies.NAME, phoneSession)).exchange())
                .hasStatus(404).bodyJson().extractingPath("$.code").isEqualTo("MAILBOX_NOT_FOUND");
    }

    @Test
    void 되찾기_응답은_캐시되지_않는다() {
        assertThat(recover(FIRST_TOKEN).getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
    }
}
