-- #395: 보관 기간이 끝난 정확 좌표를 주기적으로 파기한다.
-- 기존 active_user_presence_expiry_idx는 receive_allowed = TRUE 행만 담아 수신을 끈 사용자의 좌표를 찾지 못한다.
CREATE INDEX active_user_presence_purge_idx
    ON active_user_presence (expires_at);

-- 원점이 남은 audience는 만료 전 질문글뿐이라 부분 인덱스가 작게 유지된다.
CREATE INDEX post_audience_origin_purge_idx
    ON post_audience (post_id) WHERE origin_position_ciphertext IS NOT NULL;
