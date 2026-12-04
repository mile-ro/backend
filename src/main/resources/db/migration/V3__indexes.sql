-- 조회용 인덱스. 추가만 한다(롤링 배포 중 두 버전이 한 DB를 같이 쓴다).
-- PostgreSQL은 FK 컬럼에 인덱스를 자동으로 만들지 않는다.

CREATE INDEX letters_sender_id_idx ON letters (sender_id);
CREATE INDEX deliveries_recipient_user_id_idx ON deliveries (recipient_user_id);
CREATE INDEX sessions_user_id_idx ON sessions (user_id);
