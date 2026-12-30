-- =============================================================================
-- 0. 인증 도메인 스키마 (auth)
-- =============================================================================
CREATE SCHEMA IF NOT EXISTS auth;

COMMENT ON SCHEMA auth IS '사용자 인증 및 자격 증명 관리';

-- =============================================================================
-- 1. 사용자 계정 (user_account)
-- =============================================================================
CREATE TABLE auth.user_account (
    id UUID PRIMARY KEY,
    username VARCHAR(100) NOT NULL UNIQUE,
    is_enabled BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

COMMENT ON TABLE auth.user_account IS '서비스 접근을 위한 인증 주체';
COMMENT ON COLUMN auth.user_account.id IS '변경되지 않는 사용자 고유 식별자 (PK)';
COMMENT ON COLUMN auth.user_account.username IS '로그인 식별자 (정규화된 값, 전체 사용자에서 중복 불가)';
COMMENT ON COLUMN auth.user_account.is_enabled IS '계정 활성화 여부 (운영자 관리)';
COMMENT ON COLUMN auth.user_account.created_at IS '계정 최초 등록 시스템 일시';
COMMENT ON COLUMN auth.user_account.updated_at IS '계정 정보 최종 변경 시스템 일시';

-- =============================================================================
-- 2. 비밀번호 자격 증명 (password_credential)
-- =============================================================================
CREATE TABLE auth.password_credential (
    user_id UUID PRIMARY KEY REFERENCES auth.user_account(id) ON DELETE RESTRICT,
    password_hash TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL
);

COMMENT ON TABLE auth.password_credential IS '사용자별 비밀번호 자격 증명';
COMMENT ON COLUMN auth.password_credential.user_id IS '사용자 고유 식별자 (Shared PK, FK)';
COMMENT ON COLUMN auth.password_credential.password_hash IS '비밀번호 해시 인코딩 문자열 (알고리즘 식별자, 버전, 비용 파라미터, Salt 및 해시 결과 포함)';
COMMENT ON COLUMN auth.password_credential.created_at IS '자격 증명 최초 등록 시스템 일시';
COMMENT ON COLUMN auth.password_credential.changed_at IS '자격 증명 최초 등록 또는 마지막 실제 비밀번호 변경 일시';

-- =============================================================================
-- 3. TOTP 자격 증명 (totp_credential)
-- =============================================================================
CREATE TABLE auth.totp_credential (
    user_id UUID PRIMARY KEY REFERENCES auth.user_account(id) ON DELETE RESTRICT,
    secret_ciphertext BYTEA NOT NULL,
    secret_nonce BYTEA NOT NULL,
    key_id VARCHAR(50) NOT NULL,
    last_accepted_time_step BIGINT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL
);

COMMENT ON TABLE auth.totp_credential IS '사용자별 TOTP 자격 증명 및 재사용 방지 상태';
COMMENT ON COLUMN auth.totp_credential.user_id IS '사용자 고유 식별자 (Shared PK, FK)';
COMMENT ON COLUMN auth.totp_credential.secret_ciphertext IS 'AES-256-GCM으로 암호화한 TOTP Secret 및 인증 태그';
COMMENT ON COLUMN auth.totp_credential.secret_nonce IS '암호문 생성에 사용한 96비트 Nonce';
COMMENT ON COLUMN auth.totp_credential.key_id IS '암호화에 사용한 외부 키의 식별자';
COMMENT ON COLUMN auth.totp_credential.last_accepted_time_step IS '마지막으로 소비한 TOTP Time Step (미소비 상태는 NULL)';
COMMENT ON COLUMN auth.totp_credential.created_at IS '자격 증명 최초 등록 시스템 일시';
COMMENT ON COLUMN auth.totp_credential.changed_at IS '자격 증명 최초 등록 또는 마지막 원본 Secret 변경 일시 (단순 키 교체 및 TOTP 소비 시 유지)';
