CREATE TABLE IF NOT EXISTS material_upload_records (
    id VARCHAR(64) PRIMARY KEY,
    material_id VARCHAR(64) NOT NULL,
    project_id VARCHAR(64) NOT NULL,
    original_file_name VARCHAR(255),
    mime_type VARCHAR(128),
    file_size BIGINT NOT NULL,
    upload_status VARCHAR(32) NOT NULL,
    error_message VARCHAR(1024),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_upload_record_material FOREIGN KEY (material_id) REFERENCES materials(id),
    CONSTRAINT fk_upload_record_project FOREIGN KEY (project_id) REFERENCES projects(id)
);

CREATE INDEX idx_upload_record_material ON material_upload_records(material_id);
