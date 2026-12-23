# 마일맵 API 계약서 (크리스마스 MVP)

> 상태: **초안**. 아티팩트 「판단이 필요한 것」의 추천안을 모두 채택했다는 가정으로 작성했다.
> 근거 표기: **[명세]** 노션 「3. API 명세」(rev 8)와 12/3 명세 대조 점검에 있는 내용, **[결정]** 추천안 채택으로 새로 정해진 내용, **[확인]** 아직 근거가 없어 확인이 필요한 내용.
> 범위: 크리스마스 마일맵 흐름. 「MVP 이후」와 「제거 예정」 API(`/api/mailboxes`, `/api/regions`, `/api/season`, 이벤트 기록, 보관하기, 새해 편지)는 다루지 않는다.

## 0. 공통

| 항목 | 내용 |
|---|---|
| 기준 주소 | `/api` |
| 인증 | 세션 쿠키(HttpOnly). `POST /api/sessions`로 발급. 세션이 필요한 API에서 쿠키가 없거나 만료되면 `401 NO_SESSION` |
| 시간 | 모든 시각은 ISO-8601(KST 오프셋 포함). 시각 판단(열기, 닫기)은 서버 시각만 사용 |
| 에러 본문 | `{ "code": "...", "message": "..." }` (기존 `ErrorResponse`). 요청 형식 오류(깨진 JSON, 길이·형식 검증 실패)는 `400 INVALID_REQUEST` |
| 세션 | 쿠키 이름 `session`, 유효기간 90일 |
| 프런트가 의존하는 것 | 요청 본문이 있으면 `Content-Type: application/json`. 응답 `Date` 헤더는 프런트가 서버 시각을 잡는 데 쓴다(`serverNow()`) |
| 마일맵 ID | `milemapId` = `maps.public_id` (UUID). 내부 숫자 `map_id`는 밖으로 나가지 않는다 **[결정 F1]** |
| 공유 링크 | `https://milero.kr/c/{milemapId}` (UUID 그대로) **[결정 Q1]** |
| 관리 링크 | `https://milero.kr/m/{관리토큰}`. 서버에는 해시만 저장, 원문은 만들 때와 새로 받을 때 1회만 응답 |
| 편지 ID | `letterId` (BIGINT) |

### 시즌 상수 (서버 고정값) **[결정 Q2]**

| 이름 | 값 |
|---|---|
| 만들기 가능 기간 | 12/1 00:00 ~ 12/24 23:59:59 KST (그 밖에는 `403 SEASON_CLOSED`) |
| 열리는 시각 `opens_at` | 12/25 00:00 KST (마일맵을 만들 때 기록) |
| 시즌 종료 | 다음 해 1/1 00:00 KST (= 12/31 24시) |

### 마일맵 상태 `status` (저장하지 않고 계산) **[결정 Q2]**

위에서부터 먼저 맞는 것을 쓴다.

| 상태 | 조건 |
|---|---|
| `CLOSED` | 지금 ≥ 시즌 종료 |
| `COLLECTING` | 지금 < `opens_at` |
| `OPENED` | 지금 ≥ `opens_at` 이고, 센 대상 편지가 1통 이상이며 **모두** `first_opened_at`이 있음 |
| `READY_TO_OPEN` | 그 밖의 경우(편지가 0통이거나 안 연 편지가 남아 있음) |

**센 대상 편지**: `status = SEALED` 이고 `hidden_at IS NULL` 인 편지만. 쓰다 만 초안과 숨긴 편지는 핀, `letterCount`, `OPENED` 판단에서 모두 뺀다. **[명세][결정 Q3]**


### 상태별 이동 화면 **[결정]**

| 상태 | 화면 |
|---|---|
| `COLLECTING` | C03 내 마일맵(오픈 카운트다운) |
| `READY_TO_OPEN` | C05 12/25 오픈. 편지가 0통이면 「도착한 편지가 없어요」 변형(디자이너에게 화면 요청 필요) |
| `OPENED` | C07 다 본 후 |
| `CLOSED` | C08 시즌 종료 팝업 |

**0통 화면 구분 [결정]**: 새 상태나 새 필드를 만들지 않는다. 프런트는 `status = READY_TO_OPEN` 이고 `letterCount = 0`이면 C05의 「도착한 편지가 없어요」 변형을 보여준다.

### 편지 데이터 저장 구조와 암호화 **[결정: 암호화 필수]**

| 구분 | 저장 칸 | 보호 | 내용 |
|---|---|---|---|
| 본문, 본문 사진 | `letters.letter_data` (JSONB) | **앱 단계 암호화** | 암호화 전 값: `{ "content": "...", "photoKey": "letters/12/photo/uuid.jpg", "photoLayout": { "x":0.1, "y":0.2, "scale":1.2 } }` |
| 캐릭터 얼굴 | `letters.character_face_key` (TEXT, nullable) | 비공개 S3 | 적용된 PNG의 객체 키. `NULL`이면 기본 얼굴 |
| 봉투(오브제, 스티커, 누끼 키) | `letters.envelope` (JSONB) | 평문 | 도착 전에도 지도에 보여야 해서 암호화하지 않는다 |
| 닉네임, 출발 지역, 상태 | 각 칸 | 평문 | 지도 핀과 조회에 필요 |
| 한마디 `hanmadi` | `letters.hanmadi` | 평문 **[결정]** | 1:1 전용. 크리스마스 편지에서는 항상 `null`. 1:1 편지의 암호화 여부는 암호화 이슈에서 일반 편지 처리와 함께 다룬다 |

- **방식**: AWS KMS 봉투 암호화. 편지마다 `GenerateDataKey`로 데이터 키를 받아 AES-256-GCM(새 12바이트 nonce)으로 암호화하고, KMS가 암호화해 준 데이터 키(`edk`)를 같이 저장한다. KMS 키와 EC2 IAM 역할은 common#3(E2)에서 이미 만들어졌다. 명세도 「본문·사진은 저장할 때 암호화(KMS)」로 되어 있다.
- **DB에 들어가는 모양**(JSONB가 유효한 JSON이어야 해서 이 모양으로 감싼다):
  ```json
  { "v": 1, "kid": "<KMS 키 ID 또는 별칭>", "edk": "<base64 암호화된 데이터 키>", "iv": "<base64>", "ct": "<base64>" }
  ```
  `ct`는 위 평문 JSON을 암호화한 값(인증 태그 포함). 열 때는 `edk`를 KMS `Decrypt`로 풀어서 쓴다(편지 한 통을 열 때마다 KMS 호출이 한 번 든다).
- **키**: 마스터 키는 KMS가 관리한다(코드·환경 변수·저장소에 키를 두지 않는다). 서버는 EC2 IAM 역할로 `GenerateDataKey`와 `Decrypt`만 호출한다. KMS 키를 삭제하면 편지를 복구할 수 없으므로 삭제 보호와 키 회전 정책이 필요하다(**[확인]** 인프라 담당).
- **책임 경계**: 엔티티(`Letter`)는 암호문 문자열만 가진다. 암호화와 복호화는 `LetterDataCipher`(인프라 계층)가 하고, 서비스가 저장 전에 `encrypt`, 열기 응답 전에 `decrypt`를 부른다. 도메인은 암호화를 모른다.
- **옛 데이터**: 기존 1:1 편지의 `letter_data`는 `v` 필드가 없는 평문이다. 복호화할 때 `v`가 없으면 평문으로 읽고, 쓸 때는 항상 암호화한다.
- **DB 방어선(V4)**: 마일맵(MAILBOX) 편지의 `letter_data`는 비었거나 `v`와 `ct`가 있는 모양이어야 한다(`letters_mailbox_data_chk`). 평문이 실수로 들어가면 DB가 거절한다. 1:1 편지는 옛 평문 때문에 제외. 구현: `LetterDataCipher`(`letter/infra`), KMS 키는 환경 변수 `KMS_KEY_ID`.
- **배포 주의**: 새 버전이 암호화한 1:1 편지를 옛 버전이 읽으면 깨진다(두 버전이 같은 DB를 쓰는 롤링 배포 구간). 구간을 짧게 두거나 옛 버전이 내려간 뒤에 1:1 편지를 열어야 한다. 크리스마스 편지는 옛 버전이 모르는 종류라 영향이 없다.
- **사진 파일 자체**: S3 서버 측 암호화(SSE-KMS)를 켠다. 파일 읽기 주소는 12/25 0시 이후, 주인에게만 짧게 유효한 주소로 내려간다.
- 암호화된 본문은 DB에서 검색할 수 없다(검색 기능은 없으니 문제없다).

---

> **Swagger**: 화면 흐름 순서로 정리한 명세가 `/api/swagger-ui.html`(Caddy가 `/api/*`만 백엔드로 보내므로 `/api` 아래에 둔다)에 있다(기본은 꺼져 있고 `SWAGGER_ENABLED=true`로 켠다. 운영에서는 켜지 않는다). 새 API를 만들면 `OpenApiConfig`의 `SPECS`에 화면·요약·에러 표를 한 줄 추가한다.

## 1. 세션

### POST `/api/sessions`
쿠키가 없을 때 익명 사용자와 세션을 만든다. 이미 쓸 수 있는 쿠키가 있으면 그대로 쓴다. **[명세]**

- 요청: 본문 없음
- 응답: 본문 없음, `Set-Cookie: session=...`(90일)
- `201` 새로 만들고 쿠키를 심음
- `200` 이미 쓸 수 있는 쿠키가 있음

### GET `/api/me`
```json
{ "milemapId": "3f2a8c1e-...", "hasMailbox": true, "draftLetterId": 12, "emailVerified": false }
```
- `milemapId`: 내가 만든 마일맵이 없으면 `null`
- `draftLetterId`: 쓰던 초안이 있으면 번호, 없으면 `null`
- `401 NO_SESSION` 처음 온 사람(에러가 아니라 신호로 쓴다)
- 구현 메모(#39): `milemapId`는 내 PERSONAL 마일맵만 본다(장소 우체통 PLACE는 제외). `hasMailbox`는 `milemapId != null`과 같다. `emailVerified`는 `users.verified_at`. `draftLetterId`는 지금 항상 `null`(`POST /api/letters`가 쓰던 초안을 `200`으로 돌려주므로 따로 줄지 확인 중). 응답은 `Cache-Control: no-store`.

---

## 2. 마일맵

### POST `/api/milemaps` 마일맵 만들기
세션 필요. **[명세]**

요청
```json
{ "name": "혜지", "sigunguCode": "11440" }
```
- `name`: 1~20자, 제어문자 불가. 닉네임과 마일맵 이름을 하나로 쓴다. 「○○님의 마일맵」은 프런트가 붙인다.
- `sigunguCode`: 시군구 코드 5자리. 좌표는 받지 않는다.

응답 `201`
```json
{
  "milemapId": "3f2a8c1e-...",
  "name": "혜지",
  "shareUrl": "https://milero.kr/c/3f2a8c1e-...",
  "manageUrl": "https://milero.kr/m/<토큰>",
  "status": "COLLECTING",
  "letterCount": 0
}
```
`manageUrl` 원문은 이 응답에서 한 번만 내려간다.

| 코드 | code | 의미 |
|---|---|---|
| 400 | `INVALID_REQUEST` | 이름이 비었거나 20자 초과이거나 제어문자가 있음 |
| 401 | `NO_SESSION` | 세션 없음 |
| 403 | `SEASON_CLOSED` | 만들 수 있는 기간(12/1~12/24)이 아님 |
| 400 | `INVALID_LOCATION` | 시군구 코드가 없거나 없는 코드 |
| 409 | `MAILBOX_ALREADY_EXISTS` | 이미 내 마일맵이 있음(사용자당 1개) |

판정 순서: 세션(401) → 이름 검증(400 `INVALID_REQUEST`) → 기간(403) → 시군구 코드(400) → 이미 있음(409).

### GET `/api/milemaps/{milemapId}` 마일맵 보기
**인증 필요 없음.** 주인과 친구가 같은 주소를 쓴다. 쿠키가 있으면 주인 여부를 판단한다. **[명세]**

응답 `200`
```json
{
  "milemapId": "3f2a8c1e-...",
  "name": "혜지",
  "status": "COLLECTING",
  "letterCount": 6,
  "ownerSigunguCode": "11440",
  "pins": [
    {
      "letterId": 12,
      "senderNickname": "커비",
      "envelopeDesign": "SOCK",
      "envelopeImageUrl": "https://s3...",
      "departureSigunguCode": "26350",
      "departedAt": "2026-12-03T21:10:00+09:00",
      "arrivedAt": "2026-12-24T09:00:00+09:00",
      "openedAt": null
    }
  ],
  "isOwner": true,
  "shareUrl": "https://milero.kr/c/3f2a8c1e-...",
  "unlockScore": 3
}
```
- `pins`와 `letterCount`는 **센 대상 편지**만 포함한다.
- `unlockScore`: 랜드마크 해금 점수. 센 대상 편지로만 계산하고(열었는지는 보지 않는다), 주인과 친구에게 같은 값이다. 점수 = 편지가 온 서로 다른 시·군 수 + (서로 다른 보낸 사람 10명 이상이 보낸 시·군 수). 시·군 묶음은 서울·광역시는 시·도 하나, 광주(12200~12399)는 하나, 광역시 안의 군과 일반 군은 각각 하나, `수원시장안구`처럼 시+구는 시 하나다(프론트 `cityKey`와 같은 규칙). 프론트는 1 · 3 · 5 · 10점에서 랜드마크 0 · 1 · 2 · 3번을 연다. **[결정]**
- `envelopeImageUrl`: 누끼 이미지가 있을 때만 값이 있고, 없으면 `null`. 짧게 유효한 S3 읽기 주소다. **[명세]**
- `pins[].arrivedAt`: 이미 도착한 편지에만 값이 있고(도착 시각, KST), 아직 가는 중이거나 배송 기록이 없으면 `null`. 프론트는 `null`이면 이동 중으로 그린다.
- `pins[].characterFaceUrl`: 편지에 캐릭터 얼굴이 있으면 값이 있고(짧게 유효한 S3 읽기 주소), 기본 얼굴이면 `null`. 보는 사람과 상관없이 주인·친구·쿠키 없는 사람 모두에게 같다.
- `pins[].openedAt`: 주인이 처음 연 시각(KST). 안 열었으면 `null`. 주인에게만 주고 친구에게는 항상 `null`.
- 주인이 아닌 경우: `isOwner=false`, `shareUrl=null`, `pins[].letterId=null`, `pins[].openedAt=null`.
- 쿠키를 잃은 주인은 `isOwner=false`로 보인다(친구처럼). 관리 링크로 되찾은 뒤 다시 호출한다.
- `404` 없는 마일맵.
- 구현 메모(#38): 컨트롤러는 `@LoginUser(required = false)`로 받는다. 쿠키가 없으면 세션을 조회하지 않고, 만료·폐기된 쿠키도 `401`이 아니라 친구(`isOwner=false`)로 본다. 핀은 봉인한 순서(`sealed_at`). `departedAt`은 봉인 시각(KST, `+09:00`). `envelopeDesign`·`envelopeImageUrl`은 `letters.envelope`의 `design`·`envelopeImageKey`에서 만들고, 읽기 주소는 presigned GET 5분(`app.s3.read-url-ttl-seconds`). 응답은 `Cache-Control: no-store`.

### POST `/api/milemaps/sessions` 관리 링크로 주인 세션 받기
요청: 본문 `{ "token": "..." }` **[결정]** (토큰이 서버 접속 기록에 남지 않게 URL이 아니라 본문으로 받는다. 자동 진입과 붙여넣기가 같은 계약)

응답 `200`
```json
{ "milemapId": "3f2a8c1e-..." }
```
+ `Set-Cookie`(그 마일맵 주인의 세션)

| 코드 | code | 의미 |
|---|---|---|
| 400 | `INVALID_REQUEST` | 토큰이 비었음 |
| 404 | `INVALID_MANAGE_TOKEN` | 없는 토큰, 또는 새로 받아서 무효가 된 옛 토큰 |

기존 주인에게 세션만 새로 발급한다(새 사용자를 만들지 않는다). 이미 다른 세션 쿠키가 있어도 주인 세션으로 덮어쓴다. 응답은 `Cache-Control: no-store`. 구현: `SessionService.issueFor`, `ManageLinkController`(backend#8).

### POST `/api/milemaps/{milemapId}/manage-link` 관리 링크 새로 받기
세션 필요. 요청 본문 없음. **[명세]**

응답 `201`
```json
{ "manageUrl": "https://milero.kr/m/<새 토큰>" }
```
- 새 해시로 덮어쓴다. 옛 링크는 이 순간부터 무효(404).
- 지금 브라우저의 세션만 남기고 주인의 다른 세션은 모두 끊는다(링크가 새어 남이 세션을 받아 갔을 수 있어서). **[결정 12/4 카일]**
- `401 NO_SESSION`, `403 NOT_MAILBOX_OWNER`(쿠키가 이 마일맵 주인이 아님), `404 MAILBOX_NOT_FOUND`(없는 마일맵, UUID 모양이 아닌 ID 포함). 응답은 `Cache-Control: no-store`.
- 링크 앞부분은 환경 변수 `MANAGE_LINK_URL_PREFIX`(기본 `https://milero.kr/m/`).
- 관리 링크 「다시 보기」는 없다(서버에 원문이 없다).

---

## 3. 편지

### POST `/api/letters` 편지 초안 만들기
세션 필요. C02에 들어가는 순간 한 번 부른다. **[명세]**

요청
```json
{ "milemapId": "3f2a8c1e-...", "envelopeDesign": "SOCK", "envelopeDecoration": { }, "content": "본문" }
```
`envelopeDesign`(30자 이하), `envelopeDecoration`, `content`(1,000자 이하)는 모두 생략할 수 있다. 길이를 넘기면 `400 INVALID_REQUEST`. `milemapId`가 있으면 크리스마스 편지(MAILBOX), 없으면 1:1 편지(DISTANCE)로 서버가 정한다.

응답 `201`
```json
{ "letterId": 12, "senderNickname": "커비" }
```
- 닉네임은 서버가 닉네임 풀(25개: 커비, 소니, 미니, 감자, 신지, 에디, 카일, 카티, 해나, 훈, 데이빗, 미아, 옴마, 감야, 우찬, 카본, 상현, 지니, 뚜뚜, 쳇쳇, 스카이, 테리, 도리, 로보, 아크)에서 같은 마일맵 안에서 아직 안 쓰인 이름을 무작위로 뽑는다. 풀을 다 쓰면(26통째부터) 이미 쓰인 이름에서 다시 뽑는다(번호는 붙이지 않음, 이름이 겹칠 수 있음). 고유 인덱스 `letters_map_nickname_uq`는 이 때문에 V5에서 삭제했다. **[결정 F4, 12/4 닉네임 풀·이름만·중복 허용으로 변경]**
- 뽑힌 이름 대신 쓰는 사람이 직접 적은 이름으로 바꿀 수도 있다(임시 저장 `PATCH`의 `senderNickname`, 1~10자). 직접 적은 이름은 풀과 상관없이 겹쳐도 된다. (backend#73)
- 이미 쓰던 초안이 있으면 새로 만들지 않고 그 초안을 `200`으로 돌려준다(새로 만들면 `201`). **[결정 Q5]**
- 구현 메모(#7): 상태 코드는 `ErrorCode.status()`로 정한다(기본 400, `LetterErrorCode`에서 403/404/409 지정). `milemapId`가 UUID 형식이 아니어도 `404 MAILBOX_NOT_FOUND`. 닉네임 다시 뽑기(`POST /api/letters/{id}/nickname`)도 세션 필수이며 PATCH와 같은 판정 순서다: 없는 편지 `404 LETTER_NOT_FOUND` → 내 편지 아님 `403 NOT_LETTER_OWNER` → 내 1:1 편지 `404 LETTER_NOT_FOUND` → 봉인됨 `409 ALREADY_SEALED` → 12/25 0시 이후 `409 MAILBOX_CLOSED`.
- 구현 메모(#7 보강): 같은 사용자가 같은 마일맵에 쓰던 초안(DRAFT)은 DB가 하나만 허용한다(V6, 부분 고유 인덱스 `letters_one_draft_per_map_uq`). 동시에 두 번 불러도 초안은 하나이고 나머지는 그 초안을 `200`으로 받는다. 봉인한 뒤에는 다시 쓸 수 있다. `envelopeDecoration`은 JSON 객체이고 16KB 이하여야 하며 아니면 `400 INVALID_ENVELOPE_DECORATION`(JSON `null`은 「없음」). 닉네임 다시 뽑기는 풀을 다 쓴 마일맵에서도 지금 이름은 다시 주지 않는다. 같은 마일맵에서 여러 명이 동시에 요청하면 풀이 안 찼어도 같은 이름이 나올 수 있다(V5로 고유 인덱스를 없앤 결과).
- 봉인한 뒤 같은 마일맵에 다시 편지를 쓸 수 있고, 편지 수 제한은 없다. **[결정 Q5]**

| 코드 | code | 의미 |
|---|---|---|
| 400 | `INVALID_REQUEST` | `envelopeDesign` 30자 초과, `content` 1,000자 초과, 깨진 JSON |
| 400 | `INVALID_ENVELOPE_DECORATION` | `envelopeDecoration`이 JSON 객체가 아니거나 16KB 초과 |
| 401 | `NO_SESSION` | 세션 없음 |
| 403 | `DISTANCE_LETTER_CLOSED` | 시즌 중에 `milemapId` 없이 만듦 |
| 403 | `MAILBOX_OWNER_CANNOT_WRITE` | 주인이 자기 마일맵에 편지를 만듦(프런트는 주인을 C03으로 보내지만 서버에서도 막음. 닫힘 409보다 먼저 판정. 쿠키를 잃은 주인은 새 사용자라 구분할 수 없음) |
| 404 | `MAILBOX_NOT_FOUND` | 없는 마일맵 |
| 409 | `MAILBOX_CLOSED` | 12/25 0시가 지나 닫힌 마일맵 |
| 409 | `ALREADY_WROTE` | 이 마일맵에 이미 편지를 보냄(한 사람 한 통). 쓰던 초안이 있어도 먼저 판정 |

판정 순서: 세션(401) → 요청 형식 길이 검증(400 `INVALID_REQUEST`) → `milemapId` 없음(403 `DISTANCE_LETTER_CLOSED`) → `envelopeDecoration` 검증(400) → 없는 마일맵(404) → 내 마일맵(403) → 닫힘(409) → 이미 보냄(409 `ALREADY_WROTE`). 쓰던 초안이 있으면 그 뒤에 200으로 돌려준다.

- 한 사람(같은 브라우저 세션)은 한 마일맵에 한 통만 보낸다. 관리자가 지운 편지는 세지 않는다. 쿠키를 지운 사람은 새 사용자라 구분할 수 없다.

### GET `/api/letters/{letterId}` 편지 하나 보기
세션 필요. 쓰던 편지를 다시 불러오거나 봉인 확인 화면(A08)에서 요약을 그린다. **[명세, MVP]** (목록 API는 MVP 이후)

응답 `200` (**[확인]** 정확한 칸은 명세 응답표와 맞출 것)
```json
{
  "letterId": 12,
  "senderNickname": "커비",
  "envelopeDesign": "SOCK",
  "envelopeDecoration": { "stickers": [] },
  "envelopeImageUrl": null,
  "content": "본문",
  "photo": { "url": "https://s3...", "layout": { "x": 0.1, "y": 0.2, "scale": 1.2 } },
  "characterFaceUrl": null,
  "departureSigunguCode": "26350",
  "status": "DRAFT",
  "sealedAt": null
}
```
- 본문과 사진은 쓴 사람 본인이거나 도착한 뒤 받는 사람에게만 들어 있다. 그 밖에는 `null`이다. 도착 전에는 받는 사람에게 `content`와 `photo`를 절대 주지 않는다.
- `characterFaceUrl`은 작성자 또는 편지가 도착한 수신자에게만 내려가는 임시 읽기 URL이다. 기본 얼굴이거나 도착 전이면 `null`이다.
- 12/25에 받은 편지를 여는 건 이 API가 아니라 「받은 편지 열기」다(개봉 시각을 기록해야 해서).
- `401` 세션 없음, `403 NOT_LETTER_OWNER`(내가 쓴 편지도 받은 편지도 아님), `404 LETTER_NOT_FOUND` 없는 편지 또는 1:1 편지. 이 API는 1:1 검사가 소유 검사보다 먼저라 남의 1:1 편지도 404다(`LetterViewService`). 응답은 `Cache-Control: no-store`(본문과 읽기 주소가 실린다).

### GET `/api/stats/writers` 전체 작성자 수

세션이 필요 없다. 스토리 카드에 쓴다(backend#95).

```json
{ "count": 1234 }
```

- 편지를 한 통 이상 봉인한 사람 수. 여러 통을 써도 1명이고, 쓰던 초안은 세지 않는다. 주인이 숨긴 편지는 센다.
- 사람은 세션의 사용자 기준이라, 같은 사람이 다른 브라우저에서 쓰면 따로 센다.
- 서버마다 1분 캐시한다. 최대 1분 늦을 수 있다.

### POST `/api/letters/{letterId}/nickname` 닉네임 다시 뽑기
응답 `200` `{ "senderNickname": "아크" }` (바로 저장됨). **[명세]**

| 코드 | code | 의미 |
|---|---|---|
| 401 | `NO_SESSION` | 세션 없음 |
| 403 | `NOT_LETTER_OWNER` | 내 편지가 아님 |
| 404 | `LETTER_NOT_FOUND` | 없는 편지, 또는 내 1:1 편지(남의 1:1 편지는 403) |
| 409 | `ALREADY_SEALED` | 이미 봉인 |
| 409 | `MAILBOX_CLOSED` | 12/25 0시 이후 |

판정 순서는 PATCH와 같다(없음 404 → 내 편지 아님 403 → 1:1 편지 404 → 봉인됨 → 닫힘).

### PATCH `/api/letters/{letterId}` 편지 임시 저장
보낸 칸만 바꾼다. 응답은 `204`(본문 없음). **[명세]**

| 칸 | 내용 | 저장 위치 |
|---|---|---|
| `content` | 본문, 최대 1,000자(넘으면 `400 CONTENT_TOO_LONG`) | `letter_data`(암호화) |
| `envelopeDesign` | 예: `SOCK` | `letters.envelope`(평문) |
| `envelopeDecoration` | `{ "stickers": [ { "key": "star", "x": 0.4, "y": 0.2, "scale": 1, "rotation": 0 } ] }` (`scale`, `rotation`은 생략 가능) | `letters.envelope`(평문) |
| `envelopeImageKey` | 누끼 이미지 키. 업로드 URL 응답의 `key`(예: `letters/12/envelope/<UUID>.png`)를 넣는다 | `letters.envelope`(평문) **[결정 F6]** |
| `characterFaceKey` | `CHARACTER_FACE` 업로드 URL 발급 응답의 `key`. 생략하거나 `null`이면 기존 얼굴 유지 | `letters.character_face_key` |
| `sigunguCode` | 출발 지역(5자리) | `letters.departure_sigungu_code` |
| `photoLayout` | `{ "x":0.1, "y":0.2, "scale":1.2 }` | `letter_data`(암호화) **[결정 F7]** |
| `senderNickname` | 직접 적은 닉네임. 앞뒤 공백을 빼고 1~10자, 제어문자 불가. 랜덤 뽑기(`POST …/nickname`)와 같은 칸을 바꾼다 (backend#73) | `letters.sender_nickname` |

- `envelopeImageKey`는 정규식 `^letters/{letterId}/envelope/[A-Za-z0-9-]{1,64}\.(jpg|png|webp)$`만 검사한다. 다른 편지의 키나 다른 모양이면 `400 INVALID_ENVELOPE`. 서버가 발급한 키인지, S3에 실제로 있는지는 확인하지 않는다(`photoKey`와 다름). 그래서 업로드 URL로 받은 키가 아니어도 저장은 되지만, 읽기 URL은 업로드 URL로 받은 키(`PhotoStorage`의 KEY 정규식: 이름이 UUID)에만 만들어진다. 그 밖의 키는 `envelopeImageUrl`이 `null`이다. **[결정 F6]**
- `envelope` 저장 모양 **[결정 F6]**
```json
{ "design": "SOCK",
  "decoration": { "stickers": [ { "key": "star", "x": 0.4, "y": 0.2 } ] },
  "envelopeImageKey": "letters/12/envelope/3f2a8c1e-0000-4000-8000-000000000001.png" }
```
- 봉인된 편지는 고칠 수 없다(`409 ALREADY_SEALED` **[결정]**).
- 12/25 0시(마일맵 `opensAt`)가 지나면 임시 저장도 `409 MAILBOX_CLOSED`다. 봉인 때 처음 알게 되지 않도록 프론트가 바로 안내한다. 판정 순서: 없는 편지(404 `LETTER_NOT_FOUND`) → 내 편지 아님(403 `NOT_LETTER_OWNER`) → 내 1:1 편지(404) → 봉인됨(409) → 닫힘(409) → 값 검증(400, 아래 순서). 값 검증에 걸리면 아무것도 저장하지 않는다. **[결정]**

값 검증 에러(위에서부터 먼저 걸리는 것)

| 코드 | code | 의미 |
|---|---|---|
| 400 | `CONTENT_TOO_LONG` | `content` 1,000자 초과 |
| 400 | `INVALID_REGION` | `sigunguCode`가 없는 코드 |
| 400 | `INVALID_ENVELOPE` | `envelopeDesign`이 `[A-Za-z0-9_-]` 1~30자가 아님, `envelopeDecoration`이 `stickers`만 가진 객체가 아니거나 16KB 초과·스티커 50개 초과·스티커 칸 오류, `envelopeImageKey` 모양 오류 |
| 400 | `INVALID_PHOTO_LAYOUT` | `photoLayout`이 `x`, `y`, `scale` 세 숫자가 아님 |
| 400 | `INVALID_PHOTO_KEY` / 404 `PHOTO_NOT_UPLOADED` / 400 `PHOTO_MISMATCH` | `photoKey` 검사(아래 사진 올리기) |
| 400 | `NICKNAME_REQUIRED` | `senderNickname`이 빈 값이거나 공백만 |
| 400 | `NICKNAME_TOO_LONG` | `senderNickname` 10자 초과 |
| 400 | `INVALID_NICKNAME` | `senderNickname`에 제어문자(NUL 등) |

참고: `POST /api/letters`의 꾸미기 검증은 `INVALID_ENVELOPE_DECORATION`(객체·16KB만 확인)이고, PATCH는 더 엄격해서 `INVALID_ENVELOPE`다.

### 사진 올리기 (3단계)
**[명세] backend#35 반영**

1. `POST /api/letters/{letterId}/photo/upload-url`
   ```json
   { "purpose": "LETTER_PHOTO", "contentType": "image/jpeg", "contentLength": 482113 }
   ```
   응답 `200`
   ```json
   { "key": "letters/12/photo/uuid.jpg", "uploadUrl": "https://s3..." }
   ```
   - `purpose`는 `LETTER_PHOTO`(본문 사진), `ENVELOPE_IMAGE`(누끼), `CHARACTER_FACE`(캐릭터 얼굴) 중 하나다.
   - 에러(모두 `400`, 편지 판정은 404 → 403 → 봉인됨 → 닫힘까지 PATCH와 같고 그 다음. 다만 `PhotoService.editableLetter`는 1:1 편지(마일맵 없음)를 404로 막지 않고 닫힘 검사도 건너뛴다. MVP에서 1:1 편지는 만들 수 없어 실제로는 닿지 않는다): `INVALID_PURPOSE`(`purpose`가 위 두 값이 아님), `UNSUPPORTED_CONTENT_TYPE`(jpeg, png, webp만), `INVALID_CONTENT_LENGTH`(없거나 0 이하), `PHOTO_TOO_LARGE`(5MB 초과). 순서도 이 순서.
   - `key`는 `letters/{letterId}/(photo|envelope)/{UUID}.{jpg|png|webp}` 모양이다.
   - `contentLength`는 서명에 포함된다. 서명과 다른 크기나 형식으로 올리면 S3가 막는다.
   - 주소는 **60초** 동안 유효하다. 본문 사진과 누끼는 최대 **5MB**, 캐릭터 얼굴은 최대 **1 MiB**다.
2. `PUT {uploadUrl}`: S3에 파일을 직접 올린다(우리 서버를 거치지 않는다).
3. 본문 사진이면 위 `PATCH /api/letters/{letterId}`(임시 저장)에 `photoKey`를 실어 붙인다. 붙이기 전용 `PUT …/photo`는 없다.
   ```json
   { "photoKey": "letters/12/photo/uuid.jpg", "photoLayout": { "x": 0.1, "y": 0.2, "scale": 1.2 } }
   ```
   응답 `204`. 사진 키와 위치·확대는 `letter_data`(암호화)에 저장한다 **[결정 F7]**. `photoKey`만, `photoLayout`만 따로 보내도 된다.
   - `400 INVALID_PHOTO_KEY`: 이 편지의 사진 폴더(`letters/{letterId}/photo/`)가 아니거나 형식이 다름
   - `404 PHOTO_NOT_UPLOADED`: S3에 파일이 아직 없음(아무것도 저장되지 않는다)
   - `400 PHOTO_MISMATCH`: 올라간 파일의 크기·형식이 허용 조건과 다름
   누끼면 3단계 대신 위 PATCH의 `envelopeImageKey`로 묶는다.

`DELETE /api/letters/{letterId}/photo` → `204` 사진 빼기.

### 캐릭터 얼굴 적용·교체·제거 (#91)

1. 편지 작성 중 적용을 확정하면 `POST /api/letters/{letterId}/photo/upload-url`에 다음 본문을 보낸다. 원본 사진은 브라우저에서 처리한다.
   ```json
   { "purpose": "CHARACTER_FACE", "contentType": "image/png", "contentLength": 124032 }
   ```
   응답은 `200 {key, uploadUrl}`이다. 키는 `letters/{letterId}/character-face/{UUID}.png` 형태다. `contentLength`에는 양의 정수 바이트 수를 넣는다.
2. `uploadUrl`에 `Content-Type: image/png`로 완성된 **가로·세로 최대 200px의 투명 PNG(최대 1 MiB)**를 PUT한다. URL이 만료되면 새로 발급받는다.
3. 발급 후 24시간 이내에 `PATCH /api/letters/{letterId}`에 `{"characterFaceKey":"<발급받은 key>"}`를 보낸다. `204` 응답이 오면 적용된 것이다. 같은 키가 현재 연결되어 있으면 응답을 받지 못한 PATCH를 같은 키로 재시도해도 된다. 검증에 실패하면 기존 얼굴이 유지된다.
4. 기본 얼굴로 돌아가려면 `DELETE /api/letters/{letterId}/character-face`를 호출한다. 이미 기본 얼굴이어도 `204`를 반환한다.

발급·적용·교체·제거는 본인 소유의 마일맵 초안에서 작성 기간 내에만 가능하다. 세션과 편지 오류는 PATCH와 같은 순서다. 적용·교체·제거를 진행하는 동안 작성 화면은 봉인을 대기시킨다. 얼굴 없이도 봉인할 수 있다.

| 상태 | code | 조건 |
|---|---|---|
| 400 | `INVALID_CHARACTER_FACE` | 형식·용량·해상도·투명도 조건을 충족하지 않음 |
| 400 | `INVALID_CHARACTER_FACE_KEY` | 다른 편지나 용도의 키, 발급되지 않은 키, 또는 연결 기한이 지났거나 교체·제거된 키 |
| 404 | `PHOTO_NOT_UPLOADED` | 발급한 키에 업로드된 파일이 없음 |

서버는 읽어서 검증한 바이트를 별도 객체에 저장한다. 업로드 URL을 다시 사용해도 적용된 얼굴은 그대로다. 정리 작업은 발급 24시간 이후 업로드용 객체를, 읽기 URL이 만료된 뒤 교체·제거된 얼굴 객체를 삭제한다. 삭제 전 편지의 현재 연결을 확인한다. 기본 읽기 URL 유효 기간은 5분이다.

S3는 비공개로 운영한다. 서버 역할은 얼굴 업로드·보관 경로의 객체 읽기·쓰기·삭제 권한과, 미업로드 키에 대한 404를 받기 위한 버킷의 `s3:ListBucket` 권한이 필요하다. [AWS S3 GetObject 권한](https://docs.aws.amazon.com/AmazonS3/latest/API/API_GetObject.html)

### POST `/api/letters/{letterId}/seal` 봉인하기
요청 본문 없음. **[명세]**

응답 `200`
```json
{ "shareUrl": null }
```
크리스마스 편지는 항상 `null`(1:1 편지만 값이 있다).

필수 값(봉인할 때만 검사) **[결정 F3]**

| 편지 종류 | 필수 |
|---|---|
| 크리스마스(MAILBOX) | 본문, 출발 지역 |
| 1:1(DISTANCE) | 받는 사람, 본문, 한마디, 출발 지역 (**[확인]** 받는 사람 칸은 이번 V2에서 빠지므로 1:1 작업 때 다시 정함) |

한마디는 1:1 편지(`Letter.create`)에서만 쓰고 100자 이하다(`HANMADI_TOO_LONG`). 크리스마스 편지에는 한마디가 없다.

봉인하면 서버가 **한 트랜잭션**으로 한다(둘 중 하나라도 실패하면 모두 되돌린다).
- `letters`: `status = SEALED`, `sealed_at = 지금`
- `deliveries` 한 줄 생성 **[결정 F5]**
  - `recipient_user_id` = 마일맵 주인
  - `arrival_sigungu_code` = `maps.home_sigungu_code`
  - `arrived_at` = `maps.opens_at` (12/25 0시)

| 코드 | code | 의미 |
|---|---|---|
| 400 | `MISSING_FIELDS` | 필수 값이 비었음 |
| 401 | `NO_SESSION` | 세션 없음 |
| 403 | `NOT_LETTER_OWNER` | 내 편지가 아님 |
| 404 | `LETTER_NOT_FOUND` | 없는 편지, 또는 내 1:1 편지(남의 1:1 편지는 403) |
| 409 | `ALREADY_SEALED` | 이미 봉인(두 번 눌렀을 때) |
| 409 | `MAILBOX_CLOSED` | 쓰는 사이 12/25 0시가 지남 |
| 409 | `ALREADY_WROTE` | 이 마일맵에 이미 보낸 편지가 있음(한 사람 한 통) |

판정 순서: 없는 편지(404) → 내 편지 아님(403) → 1:1 편지(404) → 봉인됨(409) → 닫힘(409) → 빈 칸(400 `MISSING_FIELDS`) → 이미 보냄(409 `ALREADY_WROTE`).

### POST `/api/letters/{letterId}/open` 받은 편지 열기
세션 필요. 주인이 12/25 0시 이후 한 통씩 연다. 요청 본문 없음. **[명세]**

응답 `200`
```json
{
  "senderNickname": "커비",
  "recipientName": "혜지",
  "envelopeDesign": "SOCK",
  "envelopeDecoration": { "stickers": [] },
  "envelopeImageUrl": "https://s3...",
  "content": "혜지야 메리 크리스마스!",
  "hanmadi": null,
  "photo": { "url": "https://s3...", "layout": { "x": 0.1, "y": 0.2, "scale": 1.2 } },
  "characterFaceUrl": null,
  "departureSigunguCode": "26350",
  "arrivalSigunguCode": "11440",
  "departedAt": "2026-12-03T21:10:00+09:00",
  "arrivedAt": "2026-12-25T00:00:00+09:00"
}
```
- `recipientName`은 마일맵 주인 이름(`maps.name`), `arrivalSigunguCode`는 주인 지역.
- `hanmadi`는 크리스마스 편지에서 항상 `null`.
- `photo`는 사진이 없으면 `null`. `url`, `envelopeImageUrl`은 짧게 유효한 S3 읽기 주소.
- `characterFaceUrl`은 비공개 S3의 임시 읽기 URL이다. 기본 얼굴이면 `null`이다.
- 처음 열 때만 `first_opened_at`을 기록한다. 다시 열어도 `200`.
- 권한과 시간은 `deliveries`(`recipient_user_id`, `arrived_at`)와 서버 시각으로 판단한다.

| 코드 | code | 의미 |
|---|---|---|
| 401 | `NO_SESSION` | 세션 없음. 관리 링크로 되찾기 안내 |
| 403 | `NOT_RECIPIENT` | 그 마일맵 주인이 아님 |
| 404 | `LETTER_NOT_FOUND` | 없는 편지 또는 배송 없음 |
| 409 | `NOT_YET_ARRIVED` | 12/25 0시 KST 전 |

판정 순서: 404 → 403 → 409. 응답은 `Cache-Control: no-store`(본문과 읽기 주소가 실린다).

시즌 종료(`CLOSED`) 뒤에 열 수 있는지는 명세에 없다. **[결정]** 12/4 확정: 막지 않는다. `CLOSED` 뒤에도 도착한 편지는 열 수 있다(도착 전 열기만 `NOT_YET_ARRIVED`로 거절). 새 편지 쓰기만 `MAILBOX_CLOSED`로 막는다.

---

## 4. 화면 ↔ API 한눈에

| 화면 | 호출 |
|---|---|
| A01 랜딩 | `GET /api/me`, `POST /api/sessions` |
| A02, A07 | (호출 없음. 입력만) |
| C00 관리 링크 저장 | `POST /api/milemaps` |
| C03 내 마일맵 | `GET /api/milemaps/{id}`, `GET /api/stats/writers`(스토리 카드) |
| C03-m·n, C07 | `POST /api/milemaps/{id}/manage-link` |
| C01 친구 마일맵 | `GET /api/milemaps/{id}`, `POST /api/sessions` |
| C02 편지 쓰기 | `POST /api/letters`, `POST …/nickname`, `GET /api/letters/{id}`(다시 불러오기), `PATCH …`, 사진 3단계 |
| A03 오브제 | `PATCH /api/letters/{id}` |
| C02 얼굴 적용·제거 | `POST …/photo/upload-url`(`CHARACTER_FACE`), `PATCH`(`characterFaceKey`), `DELETE …/character-face` |
| A03-b 누끼 | `POST …/photo/upload-url`(`ENVELOPE_IMAGE`), `PATCH`(`envelopeImageKey`) |
| A08 봉인 확인 | `GET /api/letters/{id}`(요약), `POST /api/letters/{id}/seal` |
| C05, C08 | `GET /api/milemaps/{id}` (`status`로 화면 선택) |
| C06 편지 열람 | `POST /api/letters/{id}/open` |
| C09, C10, C10-b | `GET /api/me`, `POST /api/milemaps/sessions`, `GET /api/milemaps/{id}` |

## 5. 아직 확인이 필요한 것

1. ~~`POST /api/milemaps/sessions`의 요청 형식~~ → 본문 `{token}`으로 구현(backend#8).
2. ~~「마일맵 보기」의 느슨한 로그인(쿠키가 없을 때 401 대신 「주인 아님」으로 처리)~~ → `@LoginUser(required = false)`로 구현(backend#38).
3. ~~사진 `purpose` 분리와 응답 이름~~ → 확정: 업로드 URL 응답 필드는 `key`(누끼 이미지도 같은 API로 발급하므로 사진 전용 이름 `photoKey`를 쓰지 않는다). 저장된 `letter_data` 안의 칸 이름 `photoKey`는 그대로. (12/5)
4. `POST /api/letters`가 기존 초안을 돌려줄 때의 응답 코드(`200` 제안).
5. ~~봉인된 편지 PATCH 에러 코드~~ → 확정(아래).
6. ~~`CLOSED` 이후 편지 열기~~ → 확정(아래).
7. ~~카일·backend#8: 관리 링크 경로 확정과 `SessionService.issue()` 공개~~ → 위 경로로 구현, `issueFor`로 공개.
8. KMS 키 삭제 보호와 회전 정책, 서버 IAM 권한(`GenerateDataKey`, `Decrypt`) 확인(인프라 담당, common#3 기준).
9. 편지가 0통일 때의 C05 변형 화면 디자인(디자이너 요청).
10. 프런트에 전달: 누끼 스티커는 테두리·크기·회전을 이미지에 구워서 올린다.

## 6. 확정된 결정 (참고)

- 봉인된 편지를 PATCH하면 `409 ALREADY_SEALED`. (12/4)
- 12/25 0시 이후 PATCH는 `409 MAILBOX_CLOSED`. 새 초안 만들기와 같은 규칙. (12/5)
- 사진 업로드 URL 발급·삭제도 12/25 0시 이후엔 `409 MAILBOX_CLOSED`(임시 저장·새 초안과 같은 규칙). 판정 순서는 봉인됨 → 닫힘. (12/5)
- 시즌 종료(`CLOSED`) 뒤에도 편지 열기는 허용한다. 새 편지 쓰기만 막는다. 데이터 모델 변경 없음. (12/4)

- OPENED는 C07, READY_TO_OPEN은 C05, 0통이면 C05 변형.
- 누끼 스티커는 테두리·크기·회전을 이미지에 구워서 올린다. 서버는 완성된 이미지의 키(`envelopeImageKey`)만 저장한다. 일반 스티커 `stickers[]`에는 선택 칸 `scale`(기본 1), `rotation`(기본 0)을 둔다.
- 사진 올리기: 붙이기도 임시 저장 `PATCH`의 `photoKey`·`photoLayout`(`{x,y,scale}`)으로 한다(PUT 없음, backend#56). 캐릭터 얼굴 업로드용 `CHARACTER_FACE`는 #91에서 추가했다.
- 암호화 필수, `hanmadi`는 평문. 암호화는 #34와 별도 이슈로 나눈다(`LetterDataCipher`, 키 설정, 옛 데이터 처리, 테스트).
- 관리 링크 토큰은 본문 `{token}`, 초안 응답은 기존 초안 `200`, 새 초안 `201`.
