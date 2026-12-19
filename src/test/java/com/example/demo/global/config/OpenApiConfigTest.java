package com.example.demo.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Swagger를 켜고 /api/docs를 받아, 화면 순서·모든 API의 화면 배정·쿠키 인증 표시를 확인한다. */
@SpringBootTest(properties = {"springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OpenApiConfigTest {

    @Autowired MockMvcTester mvc;
    @Autowired ObjectMapper json;

    private JsonNode docs() {
        try {
            return json.readTree(mvc.get().uri("/api/docs").exchange().getResponse().getContentAsString(StandardCharsets.UTF_8));
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void 화면_태그가_흐름_순서로_나온다() {
        List<String> tags = new ArrayList<>();
        docs().get("tags").forEach(t -> tags.add(t.get("name").asString()));

        assertThat(tags).containsExactlyElementsOf(OpenApiConfig.SCREENS.keySet());
        assertThat(tags.getFirst()).isEqualTo("A01 랜딩");
        assertThat(tags.getLast()).isEqualTo("C09·C10 재진입");
    }

    @Test
    void 모든_API가_화면에_배정되어_있고_표에_없는_API가_없다() {
        List<String> found = new ArrayList<>();
        docs().get("paths").properties().forEach(path -> path.getValue().properties().forEach(op -> {
            String key = op.getKey().toUpperCase() + " " + path.getKey();
            found.add(key);
            assertThat(op.getValue().get("tags")).as(key + " 태그").isNotNull();
            assertThat(op.getValue().get("summary").asString()).as(key + " 요약").isEqualTo(OpenApiConfig.SPECS.get(key).summary());
        }));

        assertThat(found).containsExactlyInAnyOrderElementsOf(OpenApiConfig.SPECS.keySet()); // 새 API는 OpenApiConfig.SPECS에 한 줄 추가
    }

    @Test
    void 경로가_흐름_순서로_나온다() {
        List<String> paths = new ArrayList<>();
        docs().get("paths").properties().forEach(p -> paths.add(p.getKey()));

        assertThat(paths.indexOf("/api/sessions")).isLessThan(paths.indexOf("/api/milemaps"));
        assertThat(paths.indexOf("/api/letters")).isLessThan(paths.indexOf("/api/letters/{letterId}"));
        assertThat(paths.indexOf("/api/letters/{letterId}/seal")).isLessThan(paths.indexOf("/api/letters/{letterId}/open"));
    }

    @Test
    void 한_API가_쓰이는_모든_화면_아래에_나온다() {
        List<String> tags = new ArrayList<>();
        docs().at("/paths/~1api~1letters~1{letterId}/patch/tags").forEach(t -> tags.add(t.asString()));

        assertThat(tags).containsExactly("C02 편지 쓰기", "A03 오브제", "A03-b 누끼");
    }

    @Test
    void 세션_쿠키_인증이_표시되고_loginUser는_파라미터로_새지_않는다() {
        JsonNode docs = docs();

        assertThat(docs.at("/components/securitySchemes/sessionCookie/in").asString()).isEqualTo("cookie");
        assertThat(docs.at("/components/securitySchemes/sessionCookie/name").asString()).isEqualTo("session");
        assertThat(docs.at("/paths/~1api~1letters~1{letterId}~1seal/post/security/0/sessionCookie").isMissingNode()).isFalse();
        assertThat(docs.toString()).doesNotContain("\"name\":\"userId\"");
    }

    @Test
    void 캐릭터_얼굴_업로드_저장_열람_제거_계약이_표시된다() {
        JsonNode docs = docs();

        assertThat(docs.at("/components/schemas/UploadUrlRequest/properties/purpose/enum").toString())
                .contains("CHARACTER_FACE");
        assertThat(docs.at("/components/schemas/Patch/properties/characterFaceKey/type").asString()).isEqualTo("string");
        assertThat(docs.at("/components/schemas/View/properties/characterFaceUrl/type").toString())
                .contains("\"string\"", "\"null\"");
        assertThat(docs.at("/components/schemas/Opened/properties/characterFaceUrl/type").toString())
                .contains("\"string\"", "\"null\"");
        assertThat(docs.at("/paths/~1api~1letters~1{letterId}~1character-face/delete/responses/204").isMissingNode())
                .isFalse();
    }
}
