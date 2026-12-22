package com.example.demo.global.config;

import com.example.demo.global.auth.LoginUser;
import com.example.demo.session.controller.SessionCookies;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger를 「화면 흐름」 순서로 보여 준다. 화면(태그) 순서와, API마다 어느 화면에서 쓰이는지·요약·에러 표를 여기 한곳에 모아
 * 컨트롤러에는 어노테이션을 붙이지 않는다. 기준은 docs/milemap-api.md 4절(화면 ↔ API). 요청·응답 모양은 컨트롤러의 record에서 자동으로 만든다.
 * 새 API를 만들면 {@link #SPECS}에 한 줄을 더해야 한다(빠지면 OpenApiConfigTest가 실패한다).
 */
@Configuration
public class OpenApiConfig {

    static {
        SpringDocUtils.getConfig().addAnnotationsToIgnore(LoginUser.class); // @LoginUser Long userId가 쿼리 파라미터로 보이지 않게
    }

    private static final String COOKIE = "sessionCookie";

    /** 화면 흐름 순서. 주인이 만들고(C00) 친구가 쓰고(C01~A08) 12/25에 여는(C05~C06) 흐름이다. */
    static final Map<String, String> SCREENS = new LinkedHashMap<>();

    static {
        SCREENS.put("A01 랜딩", "처음 들어왔을 때. 세션을 만들고 내 상태를 확인한다.");
        SCREENS.put("C00 관리 링크 저장", "마일맵을 만들고 관리 링크를 한 번만 받는다.");
        SCREENS.put("C03 내 마일맵", "주인의 마일맵(오픈 카운트다운, 지도 핀).");
        SCREENS.put("C03-m·n·C07 관리 링크", "관리 링크를 새로 받는다(옛 링크는 무효).");
        SCREENS.put("C01 친구 마일맵", "친구가 공유 링크로 들어와 마일맵을 본다.");
        SCREENS.put("C02 편지 쓰기", "초안 만들기, 닉네임, 다시 불러오기, 임시 저장, 사진 올리기·빼기.");
        SCREENS.put("A03 오브제", "봉투 꾸미기(스티커) 임시 저장.");
        SCREENS.put("A03-b 누끼", "누끼 이미지 업로드 주소 발급 후 PATCH의 envelopeImageKey로 연결.");
        SCREENS.put("A08 봉인 확인", "요약을 확인하고 봉인한다.");
        SCREENS.put("C05·C08 오픈·시즌 종료", "status로 화면을 고른다(READY_TO_OPEN, CLOSED 등).");
        SCREENS.put("C06 편지 열람", "12/25 0시 이후 주인이 편지를 한 통씩 연다.");
        SCREENS.put("C09·C10 재진입", "쿠키를 잃은 주인이 관리 링크로 돌아온다.");
    }

    private static final String A01 = "A01 랜딩", C00 = "C00 관리 링크 저장", C03 = "C03 내 마일맵",
            MANAGE = "C03-m·n·C07 관리 링크", C01 = "C01 친구 마일맵", C02 = "C02 편지 쓰기", A03 = "A03 오브제",
            A03B = "A03-b 누끼", A08 = "A08 봉인 확인", C05 = "C05·C08 오픈·시즌 종료", C06 = "C06 편지 열람",
            C09 = "C09·C10 재진입";

    enum Auth { NONE, REQUIRED, OPTIONAL }

    record Spec(String summary, Auth auth, String details, String... screens) {}

    /** 키는 「메서드 경로」(컨트롤러의 경로 변수 이름 그대로). */
    static final Map<String, Spec> SPECS = new LinkedHashMap<>();

    static {
        SPECS.put("POST /api/sessions", new Spec("세션 만들기", Auth.NONE, """
                쿠키가 없을 때 익명 사용자와 세션을 만든다. 본문 없음, `Set-Cookie`.

                | 상태 | 의미 |
                |---|---|
                | 201 | 새로 만들고 쿠키를 심음 |
                | 200 | 이미 쓸 수 있는 쿠키가 있음 |
                """, A01, C01));
        SPECS.put("GET /api/me", new Spec("내 상태 보기", Auth.REQUIRED, """
                `milemapId`·`milemapName`은 내가 만든 마일맵의 ID와 이름(없으면 null), `draftLetterId`는 지금 항상 null.
                **401 `NO_SESSION`은 에러가 아니라 「처음 온 사람」 신호**로 쓴다. `Cache-Control: no-store`.
                """, A01, C09));
        SPECS.put("POST /api/milemaps", new Spec("마일맵 만들기", Auth.REQUIRED, """
                12/1~12/24(KST)에만 만들 수 있고 사용자당 1개. `manageUrl`의 토큰 원문은 **이 응답에서 한 번만** 내려간다.

                | 상태 | code | 의미 |
                |---|---|---|
                | 201 | | 만듦 |
                | 400 | (검증 오류) | 이름이 비었거나 20자 초과 |
                | 400 | `INVALID_LOCATION` | 시군구 코드가 없거나 없는 코드 |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `SEASON_CLOSED` | 만들 수 있는 기간이 아님 |
                | 409 | `MAILBOX_ALREADY_EXISTS` | 이미 내 마일맵이 있음 |
                """, C00));
        SPECS.put("GET /api/milemaps/{milemapId}", new Spec("마일맵 보기", Auth.OPTIONAL, """
                주인과 친구가 같은 주소를 쓴다. 쿠키가 주인 것이면 `isOwner=true`, `shareUrl`, `pins[].letterId`가 더 보인다.
                쿠키가 없거나 만료여도 401이 아니라 친구 화면이다. `status`로 화면을 고른다: `COLLECTING`(C03), `READY_TO_OPEN`(C05),
                `OPENED`(C07), `CLOSED`(C08). `pins[].departedAt`·`arrivedAt`·`openedAt`은 KST 오프셋(`+09:00`). `arrivedAt`은 도착한 편지에만(가는 중이면 null), `openedAt`은 주인에게만(안 열었으면 null) 값이 있다. `envelopeImageUrl`은 짧게 유효한 S3 주소. `unlockScore`는 랜드마크 해금 점수(시·군 수 + 서로 다른 보낸 사람 10명 이상인 시·군 수).

                | 상태 | code | 의미 |
                |---|---|---|
                | 200 | | |
                | 404 | `MAILBOX_NOT_FOUND` | 없는 마일맵(UUID 모양이 아닌 ID 포함) |
                """, C03, C01, C05, C09));
        SPECS.put("GET /api/stats/writers", new Spec("전체 작성자 수", Auth.NONE, """
                스토리 카드용. 편지를 한 통 이상 봉인한 사람 수(중복 제거, 초안 제외). 서버마다 1시간 캐시해서 최대 1시간 늦을 수 있다.
                """, C03));
        SPECS.put("POST /api/milemaps/sessions", new Spec("관리 링크로 주인 세션 받기", Auth.NONE, """
                토큰은 URL이 아니라 **본문**으로 받는다. 200이면 그 마일맵 주인의 세션 `Set-Cookie`(기존 쿠키는 덮어씀). `Cache-Control: no-store`.

                | 상태 | code | 의미 |
                |---|---|---|
                | 200 | | 주인 세션 발급 |
                | 400 | (검증 오류) | 토큰이 비었음 |
                | 404 | `INVALID_MANAGE_TOKEN` | 없는 토큰, 또는 새로 받아서 무효가 된 옛 토큰 |
                """, C09));
        SPECS.put("POST /api/milemaps/{milemapId}/manage-link", new Spec("관리 링크 새로 받기", Auth.REQUIRED, """
                새 링크를 만들면 옛 링크는 바로 무효가 되고, 지금 브라우저를 뺀 주인의 다른 세션은 끊긴다. 링크 「다시 보기」는 없다.

                | 상태 | code | 의미 |
                |---|---|---|
                | 201 | | 새 링크 |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `NOT_MAILBOX_OWNER` | 쿠키가 이 마일맵 주인이 아님 |
                | 404 | `MAILBOX_NOT_FOUND` | 없는 마일맵 |
                """, MANAGE));
        SPECS.put("POST /api/letters", new Spec("편지 초안 만들기", Auth.REQUIRED, """
                C02에 들어가는 순간 한 번 부른다. 쓰던 초안이 있으면 새로 만들지 않고 그 초안을 **200**으로 돌려준다(새로 만들면 201).
                `milemapId`가 있으면 크리스마스 편지. 닉네임은 서버가 닉네임 풀에서 뽑는다.

                | 상태 | code | 의미 |
                |---|---|---|
                | 201 / 200 | | 새로 만듦 / 쓰던 초안 |
                | 400 | `INVALID_ENVELOPE_DECORATION` | 꾸미기가 16KB 초과이거나 객체가 아님 |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `DISTANCE_LETTER_CLOSED` | `milemapId` 없이 만듦 |
                | 403 | `MAILBOX_OWNER_CANNOT_WRITE` | 주인이 자기 마일맵에 씀 |
                | 404 | `MAILBOX_NOT_FOUND` | 없는 마일맵 |
                | 409 | `MAILBOX_CLOSED` | 12/25 0시가 지나 닫힘 |
                """, C02));
        SPECS.put("POST /api/letters/{letterId}/nickname", new Spec("닉네임 다시 뽑기", Auth.REQUIRED, """
                바로 저장된다. 지금 이름은 다시 주지 않는다.

                | 상태 | code | 의미 |
                |---|---|---|
                | 200 | | 새 닉네임 |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `NOT_LETTER_OWNER` | 내 편지가 아님 |
                | 404 | `LETTER_NOT_FOUND` | 없는 편지 |
                | 409 | `ALREADY_SEALED` | 봉인된 편지 |
                """, C02));
        SPECS.put("GET /api/letters/{letterId}", new Spec("편지 하나 보기", Auth.REQUIRED, """
                쓰던 편지 다시 불러오기와 봉인 확인 요약. **쓴 사람**과 **도착한 편지의 받는 사람**에게 본문·사진·캐릭터 얼굴을 보여준다.
                `characterFaceUrl`은 임시 읽기 주소이며, 기본 얼굴 또는 도착 전이면 null이다. 도착 전에는 `content`와 `photo`도 null이다.
                `sealedAt`은 KST 오프셋(`+09:00`). 12/25에 받은 편지를 여는 것은 이 API가 아니라 `open`이다.

                | 상태 | code | 의미 |
                |---|---|---|
                | 200 | | |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `NOT_LETTER_OWNER` | 쓴 사람도 받는 사람도 아님 |
                | 404 | `LETTER_NOT_FOUND` | 없는 편지, 마일맵 없는 1:1 편지 |
                """, C02, A08));
        SPECS.put("PATCH /api/letters/{letterId}", new Spec("편지 임시 저장", Auth.REQUIRED, """
                **보낸 칸만** 바뀐다. 성공은 204(본문 없음). 본문·사진 위치·사진 키는 암호화되어 저장되고, 봉투·출발 지역은 평문이다.
                `photoKey`는 `letters/{letterId}/photo/…`만 받고 S3에 실제로 올라가 있어야 한다. `senderNickname`은 직접 적은 닉네임(앞뒤 공백을 빼고 1~10자).
                `characterFaceKey`에는 `CHARACTER_FACE`로 발급받아 업로드한 key를 넣는다. 발급 후 24시간 안에 연결하며, 현재 연결된 key는 그대로 재시도할 수 있다.
                얼굴 키를 생략하면 기존 얼굴을 유지한다. 교체에 실패하면 이전 얼굴이 유지된다.
                판정 순서: 없음 → 내 편지 아님 → 1:1 편지 → 봉인됨 → 닫힘 → 값 검증 → 닉네임 → 얼굴.

                | 상태 | code | 의미 |
                |---|---|---|
                | 204 | | 저장 |
                | 400 | `CONTENT_TOO_LONG` | 본문 1,000자 초과 |
                | 400 | `INVALID_REGION` | 없는 출발 지역 |
                | 400 | `INVALID_ENVELOPE` | 봉투 값(design·stickers·envelopeImageKey)이 올바르지 않음 |
                | 400 | `INVALID_PHOTO_LAYOUT` | 사진 위치가 `{x,y,scale}`이 아님 |
                | 400 | `INVALID_PHOTO_KEY` | 이 편지의 사진 폴더 key가 아님 |
                | 400 | `PHOTO_MISMATCH` | 올라간 파일이 허용 조건과 다름 |
                | 400 | `NICKNAME_REQUIRED` / `NICKNAME_TOO_LONG` / `INVALID_NICKNAME` | 닉네임이 비었음 / 10자 초과 / 제어문자 있음 |
                | 400 | `INVALID_CHARACTER_FACE_KEY` / `INVALID_CHARACTER_FACE` | 이 편지에 연결할 수 없는 키 / 규격에 맞지 않는 PNG |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `NOT_LETTER_OWNER` | 내 편지가 아님 |
                | 404 | `LETTER_NOT_FOUND` / `PHOTO_NOT_UPLOADED` | 없는 편지 / 올라가지 않은 사진 |
                | 409 | `ALREADY_SEALED` / `MAILBOX_CLOSED` | 봉인됨 / 12/25 0시 지남 |
                """, C02, A03, A03B));
        SPECS.put("POST /api/letters/{letterId}/photo/upload-url", new Spec("사진 업로드 주소 받기", Auth.REQUIRED, """
                `purpose`는 `LETTER_PHOTO`(본문 사진), `ENVELOPE_IMAGE`(누끼), `CHARACTER_FACE`(캐릭터 얼굴).
                받은 `uploadUrl`로 S3에 `PUT`한다(서명과 같은 `Content-Type`·`Content-Length`, **60초** 유효).
                캐릭터 얼굴은 작성자 소유의 마일맵 초안에서 가로·세로 각각 200px 이하인 투명 PNG, 최대 1 MiB를 올린다. 본문 사진과 누끼의 한도는 5MB다.
                업로드 후 PATCH에 각각 `photoKey`(+`photoLayout`), `envelopeImageKey`, `characterFaceKey`를 보낸다.

                | 상태 | code | 의미 |
                |---|---|---|
                | 200 | | `{key, uploadUrl}` |
                | 400 | `UNSUPPORTED_CONTENT_TYPE` / `INVALID_CONTENT_LENGTH` / `PHOTO_TOO_LARGE` / `INVALID_PURPOSE` | 형식·크기·용도 오류 |
                | 400 | `INVALID_CHARACTER_FACE` | 얼굴의 형식 또는 크기 선언 오류 |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `NOT_LETTER_OWNER` | 내 편지가 아님 |
                | 404 | `LETTER_NOT_FOUND` | 없는 편지 |
                | 409 | `ALREADY_SEALED` / `MAILBOX_CLOSED` | 봉인됨 / 12/25 0시 지남 |
                """, C02, A03B));
        SPECS.put("DELETE /api/letters/{letterId}/photo", new Spec("사진 빼기", Auth.REQUIRED, """
                S3 파일을 지우고 `letter_data`의 사진 칸을 비운다. 사진이 없어도 204.

                | 상태 | code | 의미 |
                |---|---|---|
                | 204 | | |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `NOT_LETTER_OWNER` | 내 편지가 아님 |
                | 404 | `LETTER_NOT_FOUND` | 없는 편지 |
                | 409 | `ALREADY_SEALED` / `MAILBOX_CLOSED` | 봉인됨 / 12/25 0시 지남 |
                """, C02));
        SPECS.put("DELETE /api/letters/{letterId}/character-face", new Spec("캐릭터 얼굴 제거", Auth.REQUIRED, """
                작성자 초안의 캐릭터 얼굴을 기본 얼굴로 되돌린다. 이미 기본 얼굴이어도 204를 반환한다.

                | 상태 | code | 의미 |
                |---|---|---|
                | 204 | | 제거 완료 또는 기본 얼굴 |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `NOT_LETTER_OWNER` | 내 편지가 아님 |
                | 404 | `LETTER_NOT_FOUND` | 없는 편지 또는 내 1:1 편지 |
                | 409 | `ALREADY_SEALED` / `MAILBOX_CLOSED` | 봉인됨 / 작성 기간 종료 |
                """, C02));
        SPECS.put("POST /api/letters/{letterId}/seal", new Spec("봉인하기", Auth.REQUIRED, """
                한 트랜잭션으로 편지를 `SEALED`로 바꾸고 마일맵 주인에게 가는 배송(`deliveries`) 한 줄을 만든다. 크리스마스 편지의 `shareUrl`은 항상 null.
                필수: 본문, 출발 지역. 봉인한 뒤에는 고칠 수 없다.

                | 상태 | code | 의미 |
                |---|---|---|
                | 200 | | 봉인 |
                | 400 | `MISSING_FIELDS` | 본문 또는 출발 지역이 비었음 |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `NOT_LETTER_OWNER` | 내 편지가 아님 |
                | 404 | `LETTER_NOT_FOUND` | 없는 편지 |
                | 409 | `ALREADY_SEALED` / `MAILBOX_CLOSED` | 이미 봉인 / 쓰는 사이 12/25 0시 지남 |
                """, A08));
        SPECS.put("POST /api/letters/{letterId}/open", new Spec("받은 편지 열기", Auth.REQUIRED, """
                마일맵 주인이 12/25 0시 이후 한 통씩 연다. 처음 열 때만 `first_opened_at`을 기록하고 다시 열어도 200. `hanmadi`는 항상 null,
                `characterFaceUrl`은 임시 읽기 주소이며 기본 얼굴이면 null이다.
                `departedAt`·`arrivedAt`은 KST 오프셋(`+09:00`). 시즌 종료(`CLOSED`) 뒤에도 열 수 있다.

                | 상태 | code | 의미 |
                |---|---|---|
                | 200 | | 편지 내용 |
                | 401 | `NO_SESSION` | 세션 없음 |
                | 403 | `NOT_RECIPIENT` | 받는 사람(마일맵 주인)이 아님 |
                | 404 | `LETTER_NOT_FOUND` | 없는 편지·배송 |
                | 409 | `NOT_YET_ARRIVED` | 12/25 0시 전 |
                """, C06));
    }

    @Bean
    OpenAPI milemapOpenApi() {
        OpenAPI api = new OpenAPI()
                .info(new Info().title("Milero 백엔드 API").version("v1").description("""
                        **화면 흐름 순서**로 묶여 있다. 한 API가 여러 화면에서 쓰이면 각 화면 아래에 모두 나온다. 기준 문서: `docs/milemap-api.md`.

                        - 기준 주소 `/api`. 인증은 세션 쿠키(`%s`, HttpOnly). 세션이 필요한 API는 쿠키가 없거나 만료면 `401 NO_SESSION`.
                        - 에러 본문은 모두 `{ "code": "...", "message": "..." }`.
                        - 본문 형식·검증 오류(에러 표의 「검증 오류」)는 모두 `400 INVALID_REQUEST`.
                        - 모든 시각은 ISO-8601 **KST 오프셋(`+09:00`)** 이다. 열기·닫기 판단은 서버 시각만 쓴다.
                        - 마일맵 ID는 UUID, 편지 ID는 숫자. 마일맵이 열리는 시각은 12/25 00:00 KST.
                        """.formatted(SessionCookies.NAME)))
                .components(new io.swagger.v3.oas.models.Components().addSecuritySchemes(COOKIE,
                        new SecurityScheme().type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.COOKIE)
                                .name(SessionCookies.NAME).description("`POST /api/sessions`로 받은 세션 쿠키")));
        SCREENS.forEach((name, desc) -> api.addTagsItem(new Tag().name(name).description(desc)));
        return api;
    }

    /** 컨트롤러가 만든 문서에 화면 태그·요약·에러 표·인증 표시를 입힌다. */
    @Bean
    OpenApiCustomizer screenFlowCustomizer() {
        return openApi -> {
            openApi.getPaths().forEach((path, item) ->
                    item.readOperationsMap().forEach((method, op) -> {
                        Spec spec = SPECS.get(method + " " + path);
                        if (spec == null) return; // 문서에 없는 주소(예: actuator)는 그대로 둔다
                        apply(op, spec);
                    }));
            sortByFlow(openApi.getPaths());
        };
    }

    /** 한 화면 안에서도 흐름 순서(SPECS에 적은 순서)로 보이게 경로를 다시 줄 세운다. 목록에 없는 경로는 뒤에 둔다. */
    private static void sortByFlow(Paths paths) {
        Map<String, PathItem> sorted = new LinkedHashMap<>();
        SPECS.keySet().forEach(key -> {
            String path = key.substring(key.indexOf(' ') + 1);
            if (paths.containsKey(path)) sorted.putIfAbsent(path, paths.get(path));
        });
        paths.forEach(sorted::putIfAbsent);
        paths.clear();
        paths.putAll(sorted);
    }

    private static void apply(Operation op, Spec spec) {
        op.setTags(List.of(spec.screens()));
        op.setSummary(spec.summary());
        op.setDescription(spec.details());
        if (spec.auth() == Auth.REQUIRED) op.addSecurityItem(new SecurityRequirement().addList(COOKIE));
        if (spec.auth() == Auth.OPTIONAL) op.addSecurityItem(new SecurityRequirement()).addSecurityItem(new SecurityRequirement().addList(COOKIE));
    }
}
