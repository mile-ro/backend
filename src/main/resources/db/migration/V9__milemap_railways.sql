-- 마일맵 기찻길(주인이 편집한 경로 점 목록). 마일맵당 한 줄, 주인이 저장한 값을 통째로 둔다.
-- 추가만 한다(롤링 배포 중 두 버전이 한 DB를 같이 쓴다).

CREATE TABLE milemap_railways (
    map_id     BIGINT      PRIMARY KEY REFERENCES maps (map_id),
    railway    JSONB       NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
