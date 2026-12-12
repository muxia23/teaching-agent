CREATE TABLE IF NOT EXISTS interactive_resource_files (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    resource_id VARCHAR(64) NOT NULL,
    file_role VARCHAR(32) NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    stored_file_name VARCHAR(255) NOT NULL,
    mime_type VARCHAR(128) NOT NULL,
    file_size BIGINT NOT NULL,
    storage_provider VARCHAR(32) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    storage_path VARCHAR(512) NOT NULL,
    checksum VARCHAR(64),
    version_no INT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    note VARCHAR(1024),
    created_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_interactive_file_project FOREIGN KEY (project_id) REFERENCES projects(id),
    CONSTRAINT fk_interactive_file_resource FOREIGN KEY (resource_id) REFERENCES interactive_resources(id)
);

CREATE INDEX idx_interactive_file_resource ON interactive_resource_files(resource_id);
CREATE INDEX idx_interactive_file_project ON interactive_resource_files(project_id);
CREATE INDEX idx_interactive_file_role_active ON interactive_resource_files(resource_id, file_role, is_active);
