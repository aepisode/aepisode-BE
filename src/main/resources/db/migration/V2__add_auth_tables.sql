CREATE TABLE auth_session (
    id            UUID         NOT NULL,
    guardian_id   BIGINT       NOT NULL,
    expires_at    TIMESTAMPTZ  NOT NULL,
    revoked_at    TIMESTAMPTZ,
    revoke_reason VARCHAR(100),
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_auth_session PRIMARY KEY (id),
    CONSTRAINT fk_auth_session_guardian FOREIGN KEY (guardian_id) REFERENCES guardian (id) ON DELETE CASCADE,
    CONSTRAINT ck_auth_session_expires_at CHECK (expires_at > created_at),
    CONSTRAINT ck_auth_session_revoked_at CHECK (revoked_at >= created_at),
    CONSTRAINT ck_auth_session_revoke_reason CHECK (revoked_at IS NULL OR revoke_reason IS NOT NULL)
);

CREATE TABLE refresh_token (
    id                  UUID         NOT NULL,
    session_id          UUID         NOT NULL,
    token_hash          VARCHAR(255) NOT NULL,
    status              VARCHAR(100) NOT NULL,
    issued_at           TIMESTAMPTZ  NOT NULL,
    expires_at          TIMESTAMPTZ  NOT NULL,
    used_at             TIMESTAMPTZ,
    rotation_request_id UUID,
    reuse_detected_at   TIMESTAMPTZ,
    replaced_by_id      UUID,
    CONSTRAINT pk_refresh_token PRIMARY KEY (id),
    CONSTRAINT uk_refresh_token_hash UNIQUE (token_hash),
    CONSTRAINT uk_refresh_token_session_request UNIQUE (session_id, rotation_request_id),
    CONSTRAINT uk_refresh_token_replaced_by UNIQUE (replaced_by_id),
    CONSTRAINT uk_refresh_token_session_id UNIQUE (session_id, id),
    CONSTRAINT fk_refresh_token_session FOREIGN KEY (session_id) REFERENCES auth_session (id) ON DELETE CASCADE,
    -- RTR 이력은 같은 로그인 세션에서 발급된 토큰끼리만 연결한다.
    CONSTRAINT fk_refresh_token_replaced_by FOREIGN KEY (session_id, replaced_by_id)
        REFERENCES refresh_token (session_id, id),
    CONSTRAINT ck_refresh_token_status CHECK (status IN ('ACTIVE', 'USED', 'REVOKED')),
    CONSTRAINT ck_refresh_token_expires_at CHECK (expires_at > issued_at)
);

-- 같은 세션에서 동시에 재발급 요청이 들어와도 활성 RT가 두 개 생성되지 않도록 한다.
CREATE UNIQUE INDEX uq_active_refresh_token ON refresh_token (session_id)
    WHERE status = 'ACTIVE';

CREATE TABLE social_credential (
    id                      BIGINT       GENERATED ALWAYS AS IDENTITY,
    guardian_id             BIGINT,
    provider                VARCHAR(100) NOT NULL,
    encrypted_refresh_token TEXT         NOT NULL,
    status                  VARCHAR(100) NOT NULL,
    retry_count             INTEGER      NOT NULL,
    next_retry_at           TIMESTAMPTZ,
    failure_code            VARCHAR(100),
    retention_expires_at    TIMESTAMPTZ,
    created_at              TIMESTAMPTZ  NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_social_credential PRIMARY KEY (id),
    CONSTRAINT uk_social_credential_guardian_provider UNIQUE (guardian_id, provider),
    CONSTRAINT fk_social_credential_guardian FOREIGN KEY (guardian_id) REFERENCES guardian (id) ON DELETE SET NULL,
    CONSTRAINT ck_social_credential_retry_count CHECK (retry_count >= 0)
);

CREATE INDEX idx_auth_session_guardian ON auth_session (guardian_id);
CREATE INDEX idx_auth_session_expires_at ON auth_session (expires_at);
CREATE INDEX idx_social_credential_next_retry_at ON social_credential (next_retry_at);
