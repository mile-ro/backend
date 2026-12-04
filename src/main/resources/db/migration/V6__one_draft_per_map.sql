-- 한 사람이 같은 마일맵에 쓰던 초안(DRAFT)은 하나만 둔다. 동시에 두 번 눌러도 초안이 둘 생기지 않게 DB가 막는다.
-- 봉인된 편지는 제외하므로 봉인 뒤 같은 마일맵에 다시 쓸 수 있다. 마일맵 편지는 옛 버전이 쓰지 않아 롤링 배포에 안전하다.
CREATE UNIQUE INDEX letters_one_draft_per_map_uq ON letters (sender_id, map_id)
    WHERE status = 'DRAFT' AND map_id IS NOT NULL;
