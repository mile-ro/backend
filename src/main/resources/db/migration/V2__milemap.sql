-- 크리스마스 마일맵. 추가만 한다(롤링 배포 중 두 버전이 한 DB를 같이 쓴다).

CREATE TABLE maps (
    map_id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id         UUID         NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    owner_user_id     BIGINT       NOT NULL REFERENCES users (user_id),
    kind              VARCHAR(10)  NOT NULL CHECK (kind IN ('PERSONAL', 'PLACE')),
    name              VARCHAR(20)  NOT NULL,
    home_sigungu_code CHAR(5)      NOT NULL,
    manage_token_hash VARCHAR(64)  NOT NULL UNIQUE,
    opens_at          TIMESTAMPTZ  NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL
);
CREATE UNIQUE INDEX maps_one_personal_per_owner ON maps (owner_user_id) WHERE kind = 'PERSONAL';

ALTER TABLE letters ALTER COLUMN hanmadi DROP NOT NULL;
ALTER TABLE letters
    ADD COLUMN type      VARCHAR(20) NOT NULL DEFAULT 'DISTANCE' CHECK (type IN ('DISTANCE', 'MAILBOX')),
    ADD COLUMN map_id    BIGINT REFERENCES maps (map_id),
    ADD COLUMN envelope  JSONB,
    ADD COLUMN hidden_at TIMESTAMPTZ;
ALTER TABLE letters ADD CONSTRAINT letters_map_chk    CHECK ((type = 'MAILBOX') = (map_id IS NOT NULL));
ALTER TABLE letters ADD CONSTRAINT letters_sealed_chk CHECK ((status = 'SEALED') = (sealed_at IS NOT NULL));
CREATE UNIQUE INDEX letters_map_nickname_uq ON letters (map_id, sender_nickname) WHERE map_id IS NOT NULL;
