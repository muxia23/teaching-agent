CREATE TABLE teacher_preferences (
    id VARCHAR(64) PRIMARY KEY,
    owner_id VARCHAR(64) NOT NULL,
    course_id VARCHAR(64),
    category VARCHAR(24) NOT NULL,
    statement VARCHAR(255) NOT NULL,
    source_text VARCHAR(1000),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    hits INT NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_teacher_preference_owner FOREIGN KEY (owner_id) REFERENCES users(id),
    CONSTRAINT fk_teacher_preference_course FOREIGN KEY (course_id) REFERENCES semester_courses(id)
);
CREATE INDEX idx_teacher_preference_owner ON teacher_preferences (owner_id, active);

CREATE TABLE preference_candidates (
    id VARCHAR(64) PRIMARY KEY,
    owner_id VARCHAR(64) NOT NULL,
    course_id VARCHAR(64),
    project_id VARCHAR(64),
    category VARCHAR(24) NOT NULL,
    statement VARCHAR(255) NOT NULL,
    source_text VARCHAR(1000),
    relation VARCHAR(16) NOT NULL,
    related_id VARCHAR(64),
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    resolved_at TIMESTAMP NULL,
    CONSTRAINT fk_preference_candidate_owner FOREIGN KEY (owner_id) REFERENCES users(id),
    CONSTRAINT fk_preference_candidate_course FOREIGN KEY (course_id) REFERENCES semester_courses(id)
);
CREATE INDEX idx_preference_candidate_owner ON preference_candidates (owner_id, status);
