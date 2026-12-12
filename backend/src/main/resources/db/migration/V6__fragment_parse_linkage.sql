ALTER TABLE fragments ADD COLUMN parse_job_id VARCHAR(64);
ALTER TABLE fragments ADD COLUMN source_type VARCHAR(32);
ALTER TABLE fragments ADD COLUMN sequence_no INT;
ALTER TABLE fragments ADD COLUMN content_summary VARCHAR(512);
ALTER TABLE fragments ADD COLUMN anchor_json TEXT;
ALTER TABLE fragments ADD COLUMN token_count INT;
ALTER TABLE fragments ADD COLUMN updated_at TIMESTAMP;

UPDATE fragments
SET source_type = COALESCE(source_type, 'PDF'),
    sequence_no = COALESCE(sequence_no, 1),
    content_summary = COALESCE(content_summary, snippet),
    anchor_json = COALESCE(anchor_json, '{}'),
    token_count = COALESCE(token_count, 0),
    updated_at = COALESCE(updated_at, created_at)
WHERE source_type IS NULL
   OR sequence_no IS NULL
   OR content_summary IS NULL
   OR anchor_json IS NULL
   OR token_count IS NULL
   OR updated_at IS NULL;

CREATE INDEX idx_fragment_parse_job ON fragments(parse_job_id);
CREATE INDEX idx_fragment_source_type ON fragments(source_type);
CREATE UNIQUE INDEX uk_fragment_parse_job_seq ON fragments(parse_job_id, sequence_no);
