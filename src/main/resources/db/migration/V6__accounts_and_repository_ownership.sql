CREATE TABLE accounts (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE auth_sessions (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    access_hash VARCHAR(64) NOT NULL UNIQUE,
    refresh_hash VARCHAR(64) NOT NULL UNIQUE,
    access_expires_at TIMESTAMPTZ NOT NULL,
    refresh_expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX auth_sessions_expiry_idx ON auth_sessions (refresh_expires_at);
CREATE INDEX auth_sessions_account_idx ON auth_sessions (account_id);

ALTER TABLE repositories ADD COLUMN account_id UUID REFERENCES accounts (id) ON DELETE CASCADE;
ALTER TABLE repositories DROP CONSTRAINT repositories_canonical_url_key;
ALTER TABLE repositories DROP CONSTRAINT repositories_owner_name_key;

CREATE UNIQUE INDEX repositories_account_url_idx ON repositories (account_id, canonical_url);
CREATE INDEX repositories_account_created_idx ON repositories (account_id, created_at DESC);
