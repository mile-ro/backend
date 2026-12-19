ALTER TABLE letters ADD COLUMN character_face_key TEXT;

CREATE TABLE character_face_uploads (
    upload_key     TEXT PRIMARY KEY,
    letter_id      BIGINT NOT NULL REFERENCES letters (letter_id),
    staging_until  TIMESTAMPTZ,
    delete_after   TIMESTAMPTZ,
    used           BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX character_face_uploads_staging_idx ON character_face_uploads (staging_until)
    WHERE staging_until IS NOT NULL;
CREATE INDEX character_face_uploads_delete_idx ON character_face_uploads (delete_after)
    WHERE delete_after IS NOT NULL;
