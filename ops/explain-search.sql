\set ON_ERROR_STOP on
-- Usage: psql --set=snapshot=UUID --set=identifier=product --file=ops/explain-search.sql
BEGIN READ ONLY;
EXPLAIN (ANALYZE, BUFFERS)
SELECT id FROM repository_snapshots
WHERE repository_id = (SELECT repository_id FROM repository_snapshots WHERE id = :'snapshot'::uuid)
    AND status = 'READY'
ORDER BY ready_at DESC LIMIT 1;

EXPLAIN (ANALYZE, BUFFERS)
SELECT c.id, f.path, ts_rank(c.search_terms, plainto_tsquery('simple', :'identifier')) AS rank
FROM code_chunks c JOIN source_files f ON f.id = c.source_file_id
WHERE f.snapshot_id = :'snapshot'::uuid
    AND (c.search_terms @@ plainto_tsquery('simple', :'identifier')
        OR f.search_terms @@ plainto_tsquery('simple', :'identifier'))
ORDER BY rank DESC, c.id LIMIT 10;

EXPLAIN (ANALYZE, BUFFERS)
SELECT c.id, e.embedding::vector(768) <=> (
    SELECT ce.embedding::vector(768) FROM code_embeddings ce
    JOIN code_chunks chunk ON ce.chunk_id = chunk.id
    JOIN source_files file ON chunk.source_file_id = file.id
    WHERE file.snapshot_id = :'snapshot'::uuid AND ce.dimensions = 768 LIMIT 1
) AS distance
FROM code_embeddings e
JOIN code_chunks c ON c.id = e.chunk_id
JOIN source_files f ON f.id = c.source_file_id
WHERE f.snapshot_id = :'snapshot'::uuid AND e.dimensions = 768
ORDER BY distance LIMIT 10;
ROLLBACK;
