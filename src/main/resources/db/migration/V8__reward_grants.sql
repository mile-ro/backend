-- 개봉 보상 지급 기록. 사용자와 보상 종류 쌍당 한 줄이라, 같은 종류는 한 번만 지급된다.
-- 종류별 지급 규칙(어떤 편지가 어떤 보상을 주는지)은 아직 정해지지 않았다. 이 테이블은 그 규칙과 무관하게 중복만 막는다.
-- 추가만 한다(롤링 배포 중 두 버전이 한 DB를 같이 쓴다).

CREATE TABLE reward_grants (
    grant_id    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users (user_id),
    reward_kind VARCHAR(32)  NOT NULL,
    letter_id   BIGINT       REFERENCES letters (letter_id) ON DELETE SET NULL,
    granted_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT reward_grants_user_kind_uq UNIQUE (user_id, reward_kind)
);
