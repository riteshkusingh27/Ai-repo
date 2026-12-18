CREATE EXTENSION IF NOT EXISTS vector;

ALTER TABLE repository_snapshots ADD COLUMN embedding_model VARCHAR(200);

CREATE TABLE code_embeddings (
    chunk_id UUID NOT NULL REFERENCES code_chunks(id) ON DELETE CASCADE,
    model_key VARCHAR(200) NOT NULL,
    model_name VARCHAR(100) NOT NULL,
    model_version VARCHAR(40) NOT NULL,
    dimensions INTEGER NOT NULL CHECK (dimensions BETWEEN 1 AND 2000),
    content_hash VARCHAR(64) NOT NULL,
    embedding VECTOR NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (vector_dims(embedding) = dimensions),
    PRIMARY KEY (chunk_id, model_key)
);

CREATE INDEX code_embeddings_cosine_hnsw_idx
    ON code_embeddings USING hnsw ((embedding::vector(768)) vector_cosine_ops)
    WHERE dimensions = 768;

CREATE INDEX repository_snapshots_embedding_ready_idx
    ON repository_snapshots (repository_id, embedding_model, ready_at DESC)
    WHERE status = 'READY';
