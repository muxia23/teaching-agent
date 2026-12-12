ALTER TABLE artifacts ADD COLUMN storage_key VARCHAR(512);

UPDATE artifacts
SET storage_key = COALESCE(storage_key, storage_path)
WHERE storage_key IS NULL;

CREATE TABLE IF NOT EXISTS generation_sources (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    generation_job_id VARCHAR(64) NOT NULL,
    source_type VARCHAR(64) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    mime_type VARCHAR(128) NOT NULL,
    file_size BIGINT NOT NULL,
    version_no INT NOT NULL,
    checksum VARCHAR(64),
    storage_provider VARCHAR(32) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    storage_path VARCHAR(512) NOT NULL,
    status VARCHAR(32) NOT NULL,
    note VARCHAR(1024),
    created_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_generation_source_project FOREIGN KEY (project_id) REFERENCES projects(id),
    CONSTRAINT fk_generation_source_job FOREIGN KEY (generation_job_id) REFERENCES generation_jobs(id)
);

CREATE INDEX idx_generation_sources_project ON generation_sources(project_id);
CREATE INDEX idx_generation_sources_job ON generation_sources(generation_job_id);
CREATE INDEX idx_generation_sources_status ON generation_sources(status);
CREATE UNIQUE INDEX uk_generation_sources_job_version ON generation_sources(generation_job_id, version_no);
