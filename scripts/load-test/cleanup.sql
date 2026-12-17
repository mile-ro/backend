-- 운영 시험 데이터 정리(단일 트랜잭션). 시험 전에 기준(건수와 최대 id)을 적어 두고, 아래 숫자를 그 값으로 바꿔 실행한다.
--   기준 = 시험 전 users/letters/maps/deliveries 건수와 최대 id. 아래 값은 2026-12-17 시험 때의 기준이다.
--   기준 id: users 6088, letters 4645, maps 427, deliveries 3 / 기준 건수: users 29, letters 7, maps 8, deliveries 3
--   "지울 건수"(1801 / 1601 / 200 / 1601)는 이번 시험이 만든 양이다. 시험마다 다르니 실행 전에 맞게 바꾼다.
-- 지울 건수가 예상과 다르거나 기준 이전 행이 시험 데이터를 참조하면 예외로 롤백한다. 끝나면 건수가 기준과 같은지 다시 검증한다.
-- 실행: psql -v ON_ERROR_STOP=1 -f cleanup.sql  (운영은 docker exec -i infra-postgres-1 psql -U <db 사용자> -d <db> ... < cleanup.sql)
BEGIN;
DO $$
DECLARE u int; l int; m int; d int;
BEGIN
  SELECT count(*) INTO u FROM users WHERE user_id>6088;
  SELECT count(*) INTO l FROM letters WHERE letter_id>4645;
  SELECT count(*) INTO m FROM maps WHERE map_id>427;
  SELECT count(*) INTO d FROM deliveries WHERE delivery_id>3;
  RAISE NOTICE '지울 대상 users=% letters=% maps=% deliveries=%',u,l,m,d;
  IF u<>1801 OR l<>1601 OR m<>200 OR d<>1601 THEN RAISE EXCEPTION '건수 불일치 users=% letters=% maps=% deliveries=%',u,l,m,d; END IF;
  IF EXISTS (SELECT 1 FROM letters WHERE letter_id<=4645 AND (map_id>427 OR sender_id>6088)) THEN RAISE EXCEPTION '기준 이전 편지가 시험 데이터를 참조'; END IF;
  IF EXISTS (SELECT 1 FROM deliveries WHERE delivery_id<=3 AND (letter_id>4645 OR recipient_user_id>6088)) THEN RAISE EXCEPTION '기준 이전 배송이 시험 데이터를 참조'; END IF;
END $$;
-- FK 순서대로 지운다
DELETE FROM archives WHERE letter_id>4645 OR user_id>6088;
DELETE FROM email_verifications WHERE letter_id>4645 OR user_id>6088;
DELETE FROM deliveries WHERE delivery_id>3;
DELETE FROM letters WHERE letter_id>4645;
DELETE FROM maps WHERE map_id>427;
DELETE FROM sessions WHERE user_id>6088;
DELETE FROM users WHERE user_id>6088;
DO $$
DECLARE u int; l int; m int; d int;
BEGIN
  SELECT count(*) INTO u FROM users; SELECT count(*) INTO l FROM letters; SELECT count(*) INTO m FROM maps; SELECT count(*) INTO d FROM deliveries;
  IF u<>29 OR l<>7 OR m<>8 OR d<>3 THEN RAISE EXCEPTION '정리 후 건수 불일치 users=% letters=% maps=% deliveries=%',u,l,m,d; END IF;
END $$;
COMMIT;
