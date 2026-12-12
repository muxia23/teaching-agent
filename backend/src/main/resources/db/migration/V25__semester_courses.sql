CREATE TABLE semester_courses (
    id VARCHAR(64) PRIMARY KEY,
    owner_id VARCHAR(64) NOT NULL,
    name VARCHAR(180) NOT NULL,
    semester VARCHAR(60) NOT NULL,
    source_name VARCHAR(255) NOT NULL,
    source_text LONGTEXT NOT NULL,
    goals_json LONGTEXT,
    status VARCHAR(24) NOT NULL,
    task_id VARCHAR(64),
    error_message VARCHAR(512),
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_semester_course_owner FOREIGN KEY (owner_id) REFERENCES users(id),
    CONSTRAINT uk_semester_course_name UNIQUE (owner_id, name, semester)
);

CREATE TABLE semester_weeks (
    course_id VARCHAR(64) NOT NULL,
    week_no INT NOT NULL,
    topic VARCHAR(160) NOT NULL,
    outline_json LONGTEXT NOT NULL,
    outline_revision INT NOT NULL DEFAULT 1,
    project_id VARCHAR(64),
    PRIMARY KEY (course_id, week_no),
    CONSTRAINT fk_semester_week_course FOREIGN KEY (course_id) REFERENCES semester_courses(id),
    CONSTRAINT fk_semester_week_project FOREIGN KEY (project_id) REFERENCES projects(id),
    CONSTRAINT uk_semester_week_project UNIQUE (project_id)
);
