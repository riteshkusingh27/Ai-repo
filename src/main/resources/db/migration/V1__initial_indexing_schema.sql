CREATE TABLE repositories (
    id UUID PRIMARY KEY,
    owner VARCHAR(39) NOT NULL,
    name VARCHAR(100) NOT NULL,
    canonical_url VARCHAR(200) NOT NULL UNIQUE,
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'INDEXING', 'INGESTED', 'READY', 'FAILED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (owner, name)
);

CREATE TABLE repository_snapshots (
    id UUID PRIMARY KEY,
    repository_id UUID NOT NULL REFERENCES repositories(id) ON DELETE CASCADE,
    commit_sha VARCHAR(40) NOT NULL CHECK (commit_sha ~ '^[0-9a-f]{40}$'),
    branch VARCHAR(255) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'INDEXING'
        CHECK (status IN ('INDEXING', 'INGESTED', 'READY', 'FAILED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ready_at TIMESTAMPTZ,
    UNIQUE (repository_id, commit_sha)
);

CREATE INDEX repository_snapshots_ready_idx
    ON repository_snapshots (repository_id, ready_at DESC)
    WHERE status = 'READY';

CREATE TABLE source_files (
    id UUID PRIMARY KEY,
    snapshot_id UUID NOT NULL REFERENCES repository_snapshots(id) ON DELETE CASCADE,
    path TEXT NOT NULL,
    language VARCHAR(40) NOT NULL,
    content_hash VARCHAR(64) NOT NULL CHECK (content_hash ~ '^[0-9a-f]{64}$'),
    content TEXT NOT NULL,
    size_bytes INTEGER NOT NULL CHECK (size_bytes > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (snapshot_id, path)
);

CREATE TABLE code_chunks (
    id UUID PRIMARY KEY,
    source_file_id UUID NOT NULL REFERENCES source_files(id) ON DELETE CASCADE,
    content TEXT NOT NULL,
    content_hash VARCHAR(64) NOT NULL CHECK (content_hash ~ '^[0-9a-f]{64}$'),
    start_line INTEGER NOT NULL CHECK (start_line > 0),
    end_line INTEGER NOT NULL CHECK (end_line >= start_line),
    class_name TEXT,
    symbol_name TEXT,
    UNIQUE (source_file_id, start_line, end_line)
);

CREATE TABLE indexing_jobs (
    id UUID PRIMARY KEY,
    repository_id UUID NOT NULL REFERENCES repositories(id) ON DELETE CASCADE,
    snapshot_id UUID REFERENCES repository_snapshots(id) ON DELETE SET NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'RUNNING', 'INGESTED', 'READY', 'FAILED')),
    stage VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    processed_files INTEGER NOT NULL DEFAULT 0 CHECK (processed_files >= 0),
    skipped_files INTEGER NOT NULL DEFAULT 0 CHECK (skipped_files >= 0),
    last_error TEXT,
    claim_token UUID,
    lease_expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX indexing_jobs_one_active_per_repo_idx
    ON indexing_jobs (repository_id) WHERE status IN ('PENDING', 'RUNNING');
CREATE INDEX indexing_jobs_queue_idx
    ON indexing_jobs (next_attempt_at, created_at) WHERE status = 'PENDING';
CREATE INDEX indexing_jobs_lease_idx
    ON indexing_jobs (lease_expires_at) WHERE status = 'RUNNING';
CREATE INDEX indexing_jobs_history_idx
    ON indexing_jobs (repository_id, created_at DESC);
CREATE INDEX indexing_jobs_snapshot_idx ON indexing_jobs (snapshot_id);
