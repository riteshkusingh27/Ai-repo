ALTER TABLE code_chunks ADD COLUMN ordinal INTEGER;

WITH numbered AS (
    SELECT id, row_number() OVER (PARTITION BY source_file_id ORDER BY start_line, end_line, id) - 1 AS ordinal
    FROM code_chunks
)
UPDATE code_chunks c SET ordinal = numbered.ordinal FROM numbered WHERE c.id = numbered.id;

ALTER TABLE code_chunks ALTER COLUMN ordinal SET NOT NULL;
ALTER TABLE code_chunks ADD CONSTRAINT chunk_positive_ordinal CHECK (ordinal >= 0);
ALTER TABLE code_chunks DROP CONSTRAINT code_chunks_source_file_id_start_line_end_line_key;
ALTER TABLE code_chunks ADD CONSTRAINT code_chunks_unique_ordinal UNIQUE (source_file_id, ordinal);
