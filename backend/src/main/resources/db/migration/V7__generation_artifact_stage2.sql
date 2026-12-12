ALTER TABLE generation_jobs ADD COLUMN job_type VARCHAR(32);
ALTER TABLE generation_jobs ADD COLUMN request_payload TEXT;
ALTER TABLE generation_jobs ADD COLUMN result_summary VARCHAR(1024);
ALTER TABLE generation_jobs ADD COLUMN created_by VARCHAR(64);
ALTER TABLE generation_jobs ADD COLUMN updated_at TIMESTAMP;

UPDATE generation_jobs
SET job_type = COALESCE(job_type, CASE WHEN output_type = 'COURSEWARE' THEN 'SLIDE_DECK' ELSE 'LESSON_PLAN' END),
    request_payload = COALESCE(request_payload, '{}'),
    result_summary = COALESCE(result_summary, 'legacy'),
    updated_at = COALESCE(updated_at, created_at)
WHERE job_type IS NULL OR request_payload IS NULL OR result_summary IS NULL OR updated_at IS NULL;

ALTER TABLE artifacts ADD COLUMN storage_provider VARCHAR(32);
ALTER TABLE artifacts ADD COLUMN updated_at TIMESTAMP;

UPDATE artifacts
SET storage_provider = COALESCE(storage_provider, 'stub'),
    updated_at = COALESCE(updated_at, created_at)
WHERE storage_provider IS NULL OR updated_at IS NULL;

CREATE TABLE IF NOT EXISTS generation_job_fragments (
    id VARCHAR(64) PRIMARY KEY,
    generation_job_id VARCHAR(64) NOT NULL,
    fragment_id VARCHAR(64) NOT NULL,
    sequence_no INT NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_gjf_generation_job FOREIGN KEY (generation_job_id) REFERENCES generation_jobs(id),
    CONSTRAINT fk_gjf_fragment FOREIGN KEY (fragment_id) REFERENCES fragments(id)
);

CREATE INDEX idx_gjf_generation_job ON generation_job_fragments(generation_job_id);
CREATE INDEX idx_gjf_fragment ON generation_job_fragments(fragment_id);
CREATE UNIQUE INDEX uk_gjf_job_fragment ON generation_job_fragments(generation_job_id, fragment_id);
CREATE UNIQUE INDEX uk_gjf_job_seq ON generation_job_fragments(generation_job_id, sequence_no);
