-- 마일맵 편지의 letter_data는 비었거나 암호화된 모양({v, ct 포함})이어야 한다. 평문이 실수로 들어가는 것을 막는다.
-- 1:1(DISTANCE) 편지는 옛 평문 데이터가 있어 제외. 추가만 한다(롤링 배포 중 두 버전이 한 DB를 같이 쓴다).
-- jsonb_exists(col, key)는 col ? key 와 같다(JDBC에서 ? 가 자리표시자로 읽히지 않게 함수로 씀).

ALTER TABLE letters ADD CONSTRAINT letters_mailbox_data_chk
    CHECK (type <> 'MAILBOX' OR letter_data IS NULL
           OR (jsonb_exists(letter_data, 'v') AND jsonb_exists(letter_data, 'ct')));
