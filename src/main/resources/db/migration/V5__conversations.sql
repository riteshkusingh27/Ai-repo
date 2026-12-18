ALTER TABLE repository_snapshots ADD CONSTRAINT snapshot_repository_id_key UNIQUE (repository_id, id);

CREATE TABLE conversations (
    id UUID PRIMARY KEY,
    repository_id UUID NOT NULL,
    snapshot_id UUID NOT NULL,
    title VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (repository_id, snapshot_id)
        REFERENCES repository_snapshots (repository_id, id) ON DELETE CASCADE
);

CREATE INDEX conversations_repository_updated_idx ON conversations (repository_id, updated_at DESC);

CREATE TABLE messages (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    sequence BIGINT GENERATED ALWAYS AS IDENTITY,
    role VARCHAR(12) NOT NULL CHECK (role IN ('USER', 'ASSISTANT')),
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (conversation_id, sequence)
);

CREATE TABLE message_sources (
    message_id UUID NOT NULL REFERENCES messages (id) ON DELETE CASCADE,
    source_id VARCHAR(12) NOT NULL,
    path TEXT NOT NULL,
    start_line INTEGER NOT NULL CHECK (start_line > 0),
    end_line INTEGER NOT NULL CHECK (end_line >= start_line),
    commit_sha VARCHAR(40) NOT NULL CHECK (commit_sha ~ '^[0-9a-f]{40}$'),
    url TEXT NOT NULL,
    PRIMARY KEY (message_id, source_id)
);
