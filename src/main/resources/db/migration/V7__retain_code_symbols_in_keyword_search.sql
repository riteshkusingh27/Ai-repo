CREATE OR REPLACE FUNCTION askrepo_code_terms(value TEXT) RETURNS TSVECTOR
LANGUAGE SQL IMMUTABLE PARALLEL SAFE
RETURN to_tsvector('simple', value)
    || to_tsvector(
        'simple',
        regexp_replace(
            regexp_replace(value, '([a-z0-9])([A-Z])', '\1 \2', 'g'),
            '[^[:alnum:]_]+', ' ', 'g'
        )
    );

-- Stored generated columns retain their old values until their inputs are updated.
UPDATE code_chunks SET content = content;
UPDATE source_files SET path = path;
