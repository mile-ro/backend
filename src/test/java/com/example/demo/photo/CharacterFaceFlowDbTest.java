package com.example.demo.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import com.example.demo.TestcontainersConfiguration;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.domain.MileMapKind;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.session.controller.SessionCookies;
import com.example.demo.session.exception.SessionErrorCode;
import com.example.demo.session.exception.SessionException;
import com.example.demo.session.service.SessionService;
import com.example.demo.user.domain.User;
import com.example.demo.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, CharacterFaceFlowDbTest.Signing.class})
class CharacterFaceFlowDbTest {

    private static final Instant NOW = Instant.parse("2026-12-20T00:00:00Z");
    private static final Instant OPENS_AT = Instant.parse("2026-12-24T15:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class Signing {
        @Bean
        @Primary
        S3Presigner testPresigner() {
            var credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"));
            return S3Presigner.builder().region(Region.AP_NORTHEAST_2).credentialsProvider(credentials).build();
        }
    }

    @Autowired MockMvcTester mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired MileMapRepository maps;
    @Autowired LetterRepository letters;
    @Autowired CharacterFaces faces;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean SessionService sessions;
    @MockitoBean Clock clock;
    @MockitoBean S3Client s3;
    @MockitoBean LetterDataCipher cipher;

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private Long letterId;
    private Long otherLetterId;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW);
        User writer = users.save(User.create(null, null, NOW));
        User recipient = users.save(User.create(null, null, NOW));
        User other = users.save(User.create(null, null, NOW));
        when(sessions.authenticate("writer")).thenReturn(writer.getId());
        when(sessions.authenticate("recipient")).thenReturn(recipient.getId());
        when(sessions.authenticate("other")).thenReturn(other.getId());
        when(sessions.authenticate(isNull())).thenThrow(new SessionException(SessionErrorCode.NO_SESSION));

        MileMap map = maps.save(MileMap.create(recipient, MileMapKind.PERSONAL, "혜지", "11440",
                "a".repeat(64), OPENS_AT, NOW));
        letterId = letters.save(Letter.createMailbox(writer, "커비", map, null, null, NOW)).getId();
        otherLetterId = letters.save(Letter.createMailbox(other, "다른 작성자", map, null, null, NOW)).getId();
        when(cipher.encrypt(anyString())).thenReturn("{\"v\":1,\"ct\":\"test\"}");
        when(cipher.decrypt(anyString())).thenReturn("{\"content\":\"편지 본문\"}");

        when(s3.getObject(any(GetObjectRequest.class))).thenAnswer(call -> {
            GetObjectRequest request = call.getArgument(0);
            byte[] bytes = objects.get(request.key());
            if (bytes == null) throw NoSuchKeyException.builder().statusCode(404).build();
            var response = GetObjectResponse.builder().contentType("image/png").contentLength((long) bytes.length).build();
            return new ResponseInputStream<>(response, new ByteArrayInputStream(bytes));
        });
        when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenAnswer(call -> {
            PutObjectRequest request = call.getArgument(0);
            RequestBody body = call.getArgument(1);
            try (var input = body.contentStreamProvider().newStream()) {
                objects.put(request.key(), input.readAllBytes());
            }
            return PutObjectResponse.builder().build();
        });
        when(s3.deleteObject(any(DeleteObjectRequest.class))).thenAnswer(call -> {
            DeleteObjectRequest request = call.getArgument(0);
            objects.remove(request.key());
            return DeleteObjectResponse.builder().build();
        });
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM character_face_uploads");
        jdbc.update("DELETE FROM deliveries");
        jdbc.update("DELETE FROM letters");
        jdbc.update("DELETE FROM maps");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void 적용_재시도_교체_제거와_이전_읽기_URL_보관() throws IOException {
        assertThat(view("writer")).hasStatus(200).bodyJson().extractingPath("$.characterFaceUrl").isNull();

        byte[] original = png(200, 164, 0xffff0000);
        byte[] changed = png(100, 82, 0xff00ff00);
        String first = issue(letterId, "writer", original.length);
        objects.put(first, original);
        assertThat(attach(first)).hasStatus(204);
        String firstStored = letters.findById(letterId).orElseThrow().getCharacterFaceKey();
        assertThat(firstStored).isNotEqualTo(first);
        assertThat(view("writer")).hasStatus(200).bodyJson().extractingPath("$.characterFaceUrl")
                .asString().contains(firstStored, "X-Amz-Expires=300");
        assertThat(patch("{\"envelopeDesign\":\"SOCK\"}")).hasStatus(204);

        objects.put(first, changed);
        assertThat(attach(first)).hasStatus(204);
        assertThat(objects.get(firstStored)).containsExactly(original);

        byte[] bad = png(201, 164, 0xff00ff00);
        String second = issue(letterId, "writer", bad.length);
        objects.put(second, bad);
        assertCode(attach(second), 400, "INVALID_CHARACTER_FACE");
        objects.put(second, png(164, 201, 0xff00ff00));
        assertCode(attach(second), 400, "INVALID_CHARACTER_FACE");
        byte[] corrupt = original.clone();
        corrupt[corrupt.length - 1] ^= 1;
        objects.put(second, corrupt);
        assertCode(attach(second), 400, "INVALID_CHARACTER_FACE");
        assertThat(letters.findById(letterId).orElseThrow().getCharacterFaceKey()).isEqualTo(firstStored);

        String third = issue(letterId, "writer", changed.length);
        objects.put(third, changed);
        assertThat(attach(third)).hasStatus(204);
        String thirdStored = letters.findById(letterId).orElseThrow().getCharacterFaceKey();
        assertThat(objects.get(thirdStored)).containsExactly(changed);

        assertThat(remove("writer")).hasStatus(204);
        assertThat(remove("writer")).hasStatus(204);
        assertThat(view("writer")).hasStatus(200).bodyJson().extractingPath("$.characterFaceUrl").isNull();
        when(clock.instant()).thenReturn(NOW.plusSeconds(299));
        faces.cleanExpired();
        assertThat(objects).containsKeys(firstStored, thirdStored);
        when(clock.instant()).thenReturn(NOW.plusSeconds(300));
        faces.cleanExpired();
        assertThat(objects).doesNotContainKeys(firstStored, thirdStored).containsKeys(first, second, third);
    }

    @Test
    void 발급_권한_미업로드_만료_및_정리시_연결_재확인() throws IOException {
        byte[] image = png(200, 164, 0xffff0000);
        assertCode(issueResponse(letterId, "other", "100"), 403, "NOT_LETTER_OWNER");
        assertCode(issueResponse(letterId, "writer", "100.1"), 400, "INVALID_CHARACTER_FACE");
        assertCode(issueResponse(letterId, "writer", "\"100\""), 400, "INVALID_CHARACTER_FACE");

        String foreign = issue(otherLetterId, "other", image.length);
        assertCode(attach(foreign), 400, "INVALID_CHARACTER_FACE_KEY");
        String nonexistent = "letters/" + letterId + "/character-face/00000000-0000-0000-0000-000000000000.png";
        assertCode(attach(nonexistent), 400, "INVALID_CHARACTER_FACE_KEY");
        String unused = issue(letterId, "writer", image.length);
        assertCode(attach(unused), 404, "PHOTO_NOT_UPLOADED");
        objects.put(unused, image);

        String active = issue(letterId, "writer", image.length);
        objects.put(active, image);
        when(clock.instant()).thenReturn(NOW.plus(Duration.ofHours(24)).minusSeconds(1));
        assertThat(attach(active)).hasStatus(204);
        String stored = letters.findById(letterId).orElseThrow().getCharacterFaceKey();

        when(clock.instant()).thenReturn(NOW.plus(Duration.ofHours(24)));
        assertCode(attach(unused), 400, "INVALID_CHARACTER_FACE_KEY");
        faces.cleanExpired();
        assertThat(objects).containsOnlyKeys(stored);
        assertThat(attach(active)).hasStatus(204);
        assertCode(remove("other"), 403, "NOT_LETTER_OWNER");
        when(clock.instant()).thenReturn(OPENS_AT);
        assertCode(remove("writer"), 409, "MAILBOX_CLOSED");
        assertCode(issueResponse(letterId, "writer", "100"), 409, "MAILBOX_CLOSED");
    }

    @Test
    void 관리자가_지운_편지의_만료된_업로드도_정리한다() throws IOException {
        byte[] image = png(200, 164, 0xffff0000);
        String unused = issue(letterId, "writer", image.length);
        objects.put(unused, image);
        jdbc.update("UPDATE letters SET deleted = true WHERE letter_id = ?", letterId);

        when(clock.instant()).thenReturn(NOW.plus(Duration.ofHours(24)));
        faces.cleanExpired();

        assertThat(objects).doesNotContainKey(unused);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM character_face_uploads WHERE upload_key = ?", Long.class, unused)).isZero();
    }

    @Test
    void 봉인_이후_편집은_거절하고_수신자는_도착_후_얼굴을_읽는다() throws IOException {
        byte[] image = png(200, 164, 0xffff0000);
        String key = issue(letterId, "writer", image.length);
        objects.put(key, image);
        assertThat(attach(key)).hasStatus(204);
        assertThat(patch("{\"content\":\"편지 본문\",\"sigunguCode\":\"11110\"}")).hasStatus(204);
        assertThat(post("seal", "writer")).hasStatus(200);
        assertCode(remove("writer"), 409, "ALREADY_SEALED");
        assertCode(attach(key), 409, "ALREADY_SEALED");
        assertCode(issueResponse(letterId, "writer", "100"), 409, "ALREADY_SEALED");
        assertThat(view("recipient")).hasStatus(200).bodyJson().extractingPath("$.characterFaceUrl").isNull();
        assertCode(post("open", "recipient"), 409, "NOT_YET_ARRIVED");
        assertCode(view("other"), 403, "NOT_LETTER_OWNER");
        assertCode(post("open", "other"), 403, "NOT_RECIPIENT");

        when(clock.instant()).thenReturn(OPENS_AT);
        String stored = letters.findById(letterId).orElseThrow().getCharacterFaceKey();
        assertThat(view("recipient")).hasStatus(200).bodyJson().extractingPath("$.characterFaceUrl").asString().contains(stored);
        assertThat(post("open", "recipient")).hasStatus(200).bodyJson().extractingPath("$.characterFaceUrl")
                .asString().contains(stored);
    }

    private static byte[] png(int width, int height, int color) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, color);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    private String issue(Long id, String session, int length) {
        var response = issueResponse(id, session, String.valueOf(length));
        assertThat(response).hasStatus(200).bodyJson().extractingPath("$.uploadUrl").asString().contains("X-Amz-Expires=60");
        return json.readTree(response.getResponse().getContentAsByteArray()).get("key").asString();
    }

    private MvcTestResult issueResponse(Long id, String session, String length) {
        return mvc.post().uri("/api/letters/{id}/photo/upload-url", id).cookie(cookie(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"purpose\":\"CHARACTER_FACE\",\"contentType\":\"image/png\",\"contentLength\":" + length + "}")
                .exchange();
    }

    private MvcTestResult attach(String key) {
        return patch("{\"characterFaceKey\":\"" + key + "\"}");
    }

    private MvcTestResult patch(String body) {
        return mvc.patch().uri("/api/letters/{id}", letterId).cookie(cookie("writer"))
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult view(String session) {
        return mvc.get().uri("/api/letters/{id}", letterId).cookie(cookie(session)).exchange();
    }

    private MvcTestResult post(String action, String session) {
        return mvc.post().uri("/api/letters/{id}/{action}", letterId, action).cookie(cookie(session)).exchange();
    }

    private MvcTestResult remove(String session) {
        return mvc.delete().uri("/api/letters/{id}/character-face", letterId).cookie(cookie(session)).exchange();
    }

    private static Cookie cookie(String session) {
        return new Cookie(SessionCookies.NAME, session);
    }

    private static void assertCode(MvcTestResult result, int status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
