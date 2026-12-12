CREATE TABLE IF NOT EXISTS generation_jobs (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    output_type VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    progress INT NOT NULL,
    artifact_count INT NOT NULL,
    content_profile TEXT,
    source_selection TEXT,
    render_options TEXT,
    error_message VARCHAR(1024),
    created_at TIMESTAMP NOT NULL,
    started_at TIMESTAMP,
    finished_at TIMESTAMP,
    CONSTRAINT fk_generation_project FOREIGN KEY (project_id) REFERENCES projects(id)
);

CREATE INDEX idx_generation_project ON generation_jobs(project_id);

CREATE TABLE IF NOT EXISTS artifacts (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    generation_job_id VARCHAR(64) NOT NULL,
    artifact_type VARCHAR(64) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    mime_type VARCHAR(128) NOT NULL,
    file_size BIGINT NOT NULL,
    version_no INT NOT NULL,
    checksum VARCHAR(64),
    preview_supported BOOLEAN,
    storage_path VARCHAR(512),
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_artifact_project FOREIGN KEY (project_id) REFERENCES projects(id),
    CONSTRAINT fk_artifact_generation FOREIGN KEY (generation_job_id) REFERENCES generation_jobs(id)
);

CREATE INDEX idx_artifact_project ON artifacts(project_id);
CREATE INDEX idx_artifact_generation ON artifacts(generation_job_id);

CREATE TABLE IF NOT EXISTS interactive_resources (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    generation_job_id VARCHAR(64),
    resource_type VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    description VARCHAR(1024),
    access_url VARCHAR(1024) NOT NULL,
    cover_url VARCHAR(1024),
    binding_type VARCHAR(32) NOT NULL,
    binding_id VARCHAR(64),
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_interactive_project FOREIGN KEY (project_id) REFERENCES projects(id)
);

CREATE INDEX idx_interactive_project ON interactive_resources(project_id);
