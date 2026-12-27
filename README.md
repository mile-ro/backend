# backend

마일로(milero)의 Spring Boot API 서버입니다. 크리스마스 마일맵 서비스의 세션, 마일맵, 편지, 사진 업로드를 맡습니다.

> English: Spring Boot REST API for milero (Christmas MileMap). Java 25, PostgreSQL 18, Flyway. See [Quick start](#빠른-시작) to run it locally.

## 관련 레포

| 레포 | 역할 |
| --- | --- |
| [frontend](https://github.com/mile-ro/frontend) | 웹 화면 (Next.js) |
| **backend** | 이 레포. API 서버 |
| [infra](https://github.com/mile-ro/infra) | 서버 구성, Docker Compose, 배포, 모니터링 |
| [common](https://github.com/mile-ro/common) | 협업 규칙(브랜치·커밋·PR) |

## 기술 스택

- Java 25, Spring Boot 4.1 (Web MVC, Data JPA, Validation, Actuator)
- PostgreSQL 18, Flyway (스키마 마이그레이션)
- AWS S3 (사진 업로드·조회용 presigned URL), AWS KMS (편지 데이터 암호화)
- springdoc-openapi (Swagger UI), Micrometer + Prometheus (지표)
- 테스트: JUnit 5, Testcontainers (PostgreSQL)

## 요구 사항

| 도구 | 버전 | 용도 |
| --- | --- | --- |
| JDK | 25 | 빌드·실행. 직접 설치해야 합니다 (Gradle이 자동으로 내려받지 않습니다) |
| Docker | 최신 | 로컬 DB, 테스트(Testcontainers) |

PostgreSQL을 따로 설치하지 않아도 됩니다. 아래 명령으로 Docker에 띄웁니다.

## 빠른 시작

```bash
# 1. DB 띄우기
docker run -d --name milero-db -p 5432:5432 \
  -e POSTGRES_USER=milero -e POSTGRES_PASSWORD=milero -e POSTGRES_DB=milero \
  postgres:18

# 2. 환경변수 (아래 표 참고. 로컬은 AWS 값에 아무 문자열이나 넣어도 서버는 뜹니다)
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/milero
export SPRING_DATASOURCE_USERNAME=milero
export SPRING_DATASOURCE_PASSWORD=milero
export S3_BUCKET=local-dummy
export KMS_KEY_ID=alias/local-dummy
export SWAGGER_ENABLED=true

# 3. 실행 (시작할 때 Flyway가 테이블을 만듭니다)
./gradlew bootRun
```

확인:

```bash
curl http://localhost:8080/actuator/health        # 응답에 "status":"UP"이 있으면 정상
open http://localhost:8080/api/swagger-ui.html    # Swagger UI (SWAGGER_ENABLED=true일 때, /api/swagger-ui/index.html로 이동)
```

> 더미 AWS 값으로는 사진 업로드와 편지 암호화·복호화처럼 실제 S3·KMS를 부르는 기능은 동작하지 않습니다. 이 기능까지 써 보려면 본인 AWS 계정의 버킷과 KMS 키, 자격 증명(`AWS_PROFILE` 등)이 필요합니다.

## 환경변수

`src/main/resources/application.properties`에서 읽는 값입니다.

| 이름 | 필수 | 기본값 | 설명 |
| --- | --- | --- | --- |
| `SPRING_DATASOURCE_URL` | O | - | JDBC 주소. 예: `jdbc:postgresql://localhost:5432/milero` |
| `SPRING_DATASOURCE_USERNAME` | O | - | DB 사용자. 없으면 DB가 접속을 거절해 기동에 실패합니다 |
| `SPRING_DATASOURCE_PASSWORD` | O | - | DB 비밀번호. 없으면 DB가 접속을 거절해 기동에 실패합니다 |
| `S3_BUCKET` | O | - | 사진 버킷 이름. 없으면 앱이 뜨지 않습니다 |
| `KMS_KEY_ID` | O | - | 편지 암호화 KMS 키 ID 또는 alias. 없으면 앱이 뜨지 않습니다 |
| `S3_REGION` | | `ap-northeast-2` | S3 리전 |
| `KMS_REGION` | | `ap-northeast-2` | KMS 리전 |
| `MANAGE_LINK_URL_PREFIX` | | `https://milero.kr/m/` | 관리 링크 앞부분. 뒤에 토큰이 붙습니다 |
| `SHARE_LINK_URL_PREFIX` | | `https://milero.kr/c/` | 공유 링크 앞부분. 뒤에 마일맵 ID가 붙습니다 |
| `MAP_OPENS_AT` | | (그해 12/25 0시 KST) | 새로 만드는 마일맵의 오픈 시각. 시간대까지 적습니다. 예: `2026-12-29T00:00:00+09:00`. 12월 안에서 이 시각 전까지 만들 수 있고, 이미 만든 마일맵은 바뀌지 않습니다. 모양이 틀리면 앱이 뜨지 않습니다 |
| `ADMIN_PASSWORD` | | (없음) | 관리자 화면 `/api/admin` 비밀번호(HTTP Basic, 아이디 `admin`). 비워 두면 화면이 꺼집니다(404). git에 올리지 않고 서버 `.env`에만 둡니다 |
| `SWAGGER_ENABLED` | | `false` | `true`면 Swagger UI와 `/api/docs`를 엽니다. 운영에서는 끕니다 |
| `SESSION_COOKIE_SECURE` | | `true` | 세션 쿠키 Secure 속성. http로 로컬 확인할 때만 `false` |
| `SERVER_PORT` | | `8080` | 8080이 사용 중일 때 바꿉니다 |
| `RATE_LIMIT_ENABLED` | | `true` | 쓰기 요청 IP당 횟수 제한 |
| `RATE_LIMIT_WRITES_PER_MINUTE` | | `120` | IP당 분당 쓰기 한도. 넘으면 429 |
| `RATE_LIMIT_AUTOSAVE_PER_MINUTE` | | `300` | 자동 저장(PATCH /api/letters/{id}) IP당 분당 한도. 인스턴스마다 따로 센다(서버 2대면 합산 약 2배) |

## 테스트

Docker가 켜져 있어야 합니다. 테스트가 PostgreSQL 컨테이너를 알아서 띄웁니다.

```bash
./gradlew test
```

S3·KMS 값은 `build.gradle`이 더미로 넣어 주고, KMS 클라이언트는 mock으로 바꿔 씁니다. 속도 제한은 테스트에서 꺼 두고, 한도 동작만 `WriteRateLimitFilterTest`가 따로 확인합니다.

변이 테스트(PIT)는 CI에 포함되지 않으며 수동으로 실행합니다. 순수 도메인 코드만 대상으로 합니다.

```bash
./gradlew pitest
```

## 프로젝트 구조

도메인별 패키지(`controller`, `service`, `domain`, `repository`, `exception`)로 나눕니다.

```
src/main/java/com/example/demo/
├─ session/            세션 쿠키 발급
├─ user/               내 정보(/api/me)
├─ milemap/            마일맵 생성·조회·관리 링크
├─ letter/             편지 작성·봉인·열기, 닉네임
├─ photo/              사진 업로드 URL, 조회 URL
├─ delivery/           전달 시각 계산
├─ archive/            보관
├─ emailverification/  이메일 인증
├─ sigungu/            시군구 데이터
└─ global/             인증, 설정, 예외, 속도 제한, 토큰
src/main/resources/
├─ db/migration/       Flyway (V1~V6)
└─ sigungu.csv         시군구 데이터 (출처: SIGUNGU_DATA_SOURCE.md)
```

### DB 마이그레이션

Flyway가 서버 시작 때 `src/main/resources/db/migration`의 SQL을 번호 순서로 적용합니다. 이미 적용된 파일은 고치지 않고 새 `V<번호>__설명.sql`을 추가합니다. JPA는 `ddl-auto=validate`라서 엔티티와 테이블이 다르면 서버가 뜨지 않습니다.

## 문서

| 문서 | 내용 |
| --- | --- |
| [docs/milemap-requirements.md](docs/milemap-requirements.md) | 화면별 기능 요구사항 |
| [docs/milemap-spec.md](docs/milemap-spec.md) | 데이터 모델과 API 계약서 |
| [docs/milemap-api.md](docs/milemap-api.md) | API 상세 |

## 빌드와 배포

- 이미지: `Dockerfile`이 JDK로 jar를 만들고 JRE 이미지에 담습니다. 컨테이너는 root가 아닌 사용자로 실행됩니다.
- `dev` 브랜치에 머지되면 GitHub Actions(`deploy-dev`)가 이미지를 빌드해 ECR에 올리고, 개발 서버에서 `infra` 레포의 `deploy.sh`로 하나씩 교체합니다.
- 서버는 종료 신호를 받으면 처리 중인 요청을 최대 20초까지 마저 끝내고 꺼집니다.
- `/actuator/health`와 `/actuator/prometheus`만 열려 있으며, 지표는 같은 서버의 수집기(Alloy)가 가져갑니다.

전체 서버 구성과 로컬에서 backend·frontend를 함께 띄우는 방법은 [infra](https://github.com/mile-ro/infra) 레포를 참고하세요.

## 기여

브랜치, 커밋, 이슈, PR 규칙은 [common의 CONTRIBUTING.md](https://github.com/mile-ro/common/blob/main/CONTRIBUTING.md)를 따릅니다. 작업 브랜치는 `dev`에서 분기하고 `dev`로 PR을 보냅니다.
