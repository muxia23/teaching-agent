CREATE TABLE IF NOT EXISTS users (
    id VARCHAR(64) PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    name VARCHAR(128) NOT NULL,
    email VARCHAR(128),
    role VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS user_sessions (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    access_token VARCHAR(255) NOT NULL UNIQUE,
    refresh_token VARCHAR(255) NOT NULL UNIQUE,
    access_expires_at TIMESTAMP NOT NULL,
    refresh_expires_at TIMESTAMP NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_session_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS projects (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    subject VARCHAR(64) NOT NULL,
    grade_level VARCHAR(64),
    semester VARCHAR(64),
    chapter_title VARCHAR(255),
    description TEXT,
    status VARCHAR(32) NOT NULL,
    tags VARCHAR(1024),
    owner_id VARCHAR(64) NOT NULL,
    material_count INT NOT NULL DEFAULT 0,
    parsed_material_count INT NOT NULL DEFAULT 0,
    fragment_count INT NOT NULL DEFAULT 0,
    parse_job_count INT NOT NULL DEFAULT 0,
    generation_job_count INT NOT NULL DEFAULT 0,
    artifact_count INT NOT NULL DEFAULT 0,
    interactive_resource_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_project_owner FOREIGN KEY (owner_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS materials (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    original_file_name VARCHAR(255),
    file_type VARCHAR(32) NOT NULL,
    mime_type VARCHAR(128) NOT NULL,
    file_size BIGINT NOT NULL,
    language VARCHAR(32),
    parse_status VARCHAR(32) NOT NULL,
    upload_status VARCHAR(32) NOT NULL,
    storage_path VARCHAR(512) NOT NULL,
    version_label VARCHAR(64),
    tags VARCHAR(1024),
    description TEXT,
    latest_parse_job_id VARCHAR(64),
    latest_parsed_at TIMESTAMP,
    checksum VARCHAR(64),
    page_count INT,
    slide_count INT,
    duration_seconds INT,
    detected_language VARCHAR(32),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_material_project FOREIGN KEY (project_id) REFERENCES projects(id)
);

CREATE TABLE IF NOT EXISTS parse_jobs (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    material_ids VARCHAR(1024) NOT NULL,
    parse_mode VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    progress INT NOT NULL,
    stage VARCHAR(128),
    created_at TIMESTAMP NOT NULL,
    started_at TIMESTAMP,
    finished_at TIMESTAMP,
    error_message VARCHAR(1024),
    total_materials INT,
    succeeded_materials INT,
    failed_materials INT,
    total_fragments INT,
    total_characters INT,
    CONSTRAINT fk_parse_job_project FOREIGN KEY (project_id) REFERENCES projects(id)
);

CREATE INDEX idx_project_owner ON projects(owner_id);
CREATE INDEX idx_material_project ON materials(project_id);
CREATE INDEX idx_parse_job_project ON parse_jobs(project_id);

INSERT INTO users (id, username, password_hash, name, email, role, created_at, updated_at)
VALUES ('usr_1001', 'teacher01', '123456', '张老师', 'teacher01@example.com', 'TEACHER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
