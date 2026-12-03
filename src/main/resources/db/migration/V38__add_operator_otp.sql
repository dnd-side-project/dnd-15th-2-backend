-- #377: 운영자 로그인 TOTP 2차 인증(ADR-0010).
--
-- secret은 앱이 AES-256-GCM으로 암호화한 envelope만 저장한다. 평문 secret과 key는 DB에 들어오지 않는다.
-- NULL이면 아직 등록하지 않은 운영자이고, 비밀번호가 맞아도 로그인할 수 없다. 기존 행은 NULL로 남으며,
-- 시드 설정(qello.auth.operator-seed.totp-secret)으로 등록하기 전까지 로그인하지 못하는 것은 의도한 동작이다.
--
-- 별도 테이블을 두지 않는다. 비밀번호와 OTP 실패를 같은 failed_attempt_count로 합산해 잠그므로 두 값이
-- 같은 행(같은 애그리거트)에 있어야 한다.
ALTER TABLE operator_credential
    ADD COLUMN otp_secret_ciphertext BYTEA,
    ADD COLUMN otp_last_used_step BIGINT,
    ADD CONSTRAINT ck_operator_credential_otp_last_used_step
        CHECK (otp_last_used_step IS NULL OR otp_last_used_step >= 0);

COMMENT ON COLUMN operator_credential.otp_secret_ciphertext IS
    'TOTP secret의 AES-256-GCM envelope(#377). NULL이면 OTP 미등록이며 로그인할 수 없다';
COMMENT ON COLUMN operator_credential.otp_last_used_step IS
    '마지막으로 통과한 TOTP time step(Unix 초 / 30). 이 값 이하 step의 코드는 다시 받지 않는다(#377)';

-- V34의 이벤트 CHECK에 OTP 판정 결과를 더한다. 다른 CHECK는 그대로다. OTP_FAILED는 OTP 대기 세션에서만
-- 나오므로 운영자를 항상 특정할 수 있어 operator_required CHECK를 바꾸지 않는다.
ALTER TABLE operator_access_log
    DROP CONSTRAINT ck_operator_access_log_event_type,
    ADD CONSTRAINT ck_operator_access_log_event_type
        CHECK (event_type IN ('LOGIN_SUCCEEDED', 'LOGIN_FAILED', 'LOGOUT', 'API_CALL',
                              'OTP_SUCCEEDED', 'OTP_FAILED'));

COMMENT ON COLUMN operator_access_log.result_code IS
    '로그인·OTP 실패의 오류 코드(AUT-APP-xxx). 그 밖의 이벤트는 NULL';
