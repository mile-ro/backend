-- 마일맵 보기가 map_id로 편지를 찾는데 인덱스가 없었다(V5에서 (map_id, sender_nickname) 인덱스를 지운 뒤).
-- 편지가 늘면 보기마다 letters 전체를 훑게 되므로 map_id 인덱스를 둔다.
CREATE INDEX letters_map_id_idx ON letters (map_id) WHERE map_id IS NOT NULL;
