-- 초기 스키마. 엔티티(@Entity)와 어긋나면 ddl-auto=validate 에서 앱/테스트가 실패한다.

CREATE TABLE users (
    user_id     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email       VARCHAR(255) UNIQUE,
    kakao_id    BIGINT UNIQUE,
    verified_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL
);

CREATE TABLE letters (
    letter_id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sender_id              BIGINT       NOT NULL REFERENCES users (user_id),
    sender_nickname        VARCHAR(20)  NOT NULL,
    hanmadi                VARCHAR(100) NOT NULL,
    letter_data            JSONB,
    departure_sigungu_code CHAR(5),
    share_token_hash       VARCHAR(255) UNIQUE,
    status                 VARCHAR(20)  NOT NULL CHECK (status IN ('DRAFT', 'SEALED')),
    sealed_at              TIMESTAMPTZ,
    first_opened_at        TIMESTAMPTZ,
    created_at             TIMESTAMPTZ  NOT NULL,
    updated_at             TIMESTAMPTZ  NOT NULL
);

CREATE TABLE deliveries (
    delivery_id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    letter_id            BIGINT      NOT NULL UNIQUE REFERENCES letters (letter_id),
    recipient_user_id    BIGINT      NOT NULL REFERENCES users (user_id),
    arrival_sigungu_code CHAR(5),
    arrived_at           TIMESTAMPTZ NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL
);

CREATE TABLE archives (
    archive_id  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (user_id),
    letter_id   BIGINT      NOT NULL REFERENCES letters (letter_id),
    archived_at TIMESTAMPTZ NOT NULL,
    UNIQUE (user_id, letter_id)
);

CREATE TABLE sessions (
    session_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users (user_id),
    token_hash VARCHAR(255) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ  NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL
);

CREATE TABLE email_verifications (
    verification_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         BIGINT       NOT NULL REFERENCES users (user_id),
    email           VARCHAR(255) NOT NULL,
    token_hash      VARCHAR(255) NOT NULL UNIQUE,
    purpose         VARCHAR(20)  NOT NULL CHECK (purpose IN ('DRAFT', 'SEAL', 'ARCHIVE')),
    letter_id       BIGINT       NOT NULL REFERENCES letters (letter_id),
    expires_at      TIMESTAMPTZ  NOT NULL,
    used_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL
);

CREATE TABLE letter_events (
    event_id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event      VARCHAR(20) NOT NULL CHECK (event IN ('OPEN', 'SEAL', 'SHARE')),
    letter_id  BIGINT REFERENCES letters (letter_id),
    user_id    BIGINT      NOT NULL REFERENCES users (user_id),
    source     VARCHAR(255),
    props      JSONB,
    created_at TIMESTAMPTZ NOT NULL
);
