-- 관리자 삭제는 soft delete. deleted = true면 지도·편지 수·열람·편집 어디에도 나오지 않고(Letter의 @SQLRestriction),
-- 관리자 화면 휴지통에서 되돌린다. 기존 편지는 모두 false. 주인이 숨기는 hidden_at과는 다르다.
-- 별도 인덱스는 두지 않는다: 지운 편지는 드물어 deleted만으로는 거를 게 없고, 마일맵 조회는 letters_map_id_idx로 찾는다.
ALTER TABLE letters ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE letters ADD COLUMN deleted_at TIMESTAMPTZ; -- 지운 시각(휴지통 표시용)

-- 지운 초안이 「마일맵당 초안 하나」를 차지하면 그 사람이 다시 쓸 수 없어서 지운 행은 뺀다.
DROP INDEX letters_one_draft_per_map_uq;
CREATE UNIQUE INDEX letters_one_draft_per_map_uq ON letters (sender_id, map_id)
    WHERE status = 'DRAFT' AND map_id IS NOT NULL AND NOT deleted;
