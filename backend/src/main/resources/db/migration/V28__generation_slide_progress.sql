CREATE TABLE generation_slide_progress (
    job_id VARCHAR(64) NOT NULL,
    slide_index INT NOT NULL,
    key_point INT,
    title VARCHAR(255) NOT NULL,
    status VARCHAR(16) NOT NULL,
    svg LONGTEXT,
    updated_at TIMESTAMP NOT NULL,
    PRIMARY KEY (job_id, slide_index),
    CONSTRAINT fk_slide_progress_job FOREIGN KEY (job_id) REFERENCES generation_jobs(id)
);
