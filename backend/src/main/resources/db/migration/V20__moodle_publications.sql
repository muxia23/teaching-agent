CREATE TABLE IF NOT EXISTS moodle_publications (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    moodle_course_id BIGINT NULL,
    course_url VARCHAR(512) NULL,
    status VARCHAR(32) NOT NULL,
    file_names VARCHAR(1024) NULL,
    error_message VARCHAR(1024) NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_moodle_publication_project FOREIGN KEY (project_id) REFERENCES projects(id)
);

CREATE INDEX idx_moodle_publication_project ON moodle_publications(project_id, created_at);
