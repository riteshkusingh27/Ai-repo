CREATE FUNCTION askrepo_code_terms(value TEXT) RETURNS TSVECTOR
LANGUAGE SQL IMMUTABLE PARALLEL SAFE
RETURN to_tsvector('simple', value) ||
    to_tsvector('simple', regexp_replace(value, '([a-z0-9])([A-Z])', '\1 \2', 'g'));

ALTER TABLE code_chunks ADD COLUMN search_terms TSVECTOR GENERATED ALWAYS AS (
    setweight(askrepo_code_terms(COALESCE(symbol_name, '') || ' ' || COALESCE(class_name, '')), 'A') ||
    setweight(askrepo_code_terms(content), 'C')
) STORED;

ALTER TABLE source_files ADD COLUMN search_terms TSVECTOR GENERATED ALWAYS AS (
    askrepo_code_terms(path)
) STORED;

CREATE INDEX code_chunks_search_terms_idx ON code_chunks USING gin (search_terms);
CREATE INDEX source_file_search_terms_idx ON source_files USING gin (search_terms);
