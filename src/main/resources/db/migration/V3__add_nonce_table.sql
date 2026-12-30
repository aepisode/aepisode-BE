CREATE TABLE auth_nonce (
    nonce_hash VARCHAR(64)  NOT NULL,
    provider   VARCHAR(100) NOT NULL,
    expires_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_auth_nonce PRIMARY KEY (nonce_hash)
);

CREATE INDEX idx_auth_nonce_expires_at ON auth_nonce (expires_at);
