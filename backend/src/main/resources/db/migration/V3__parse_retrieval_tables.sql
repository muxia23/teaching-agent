CREATE TABLE IF NOT EXISTS fragments (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    material_id VARCHAR(64) NOT NULL,
    material_title VARCHAR(255),
    fragment_type VARCHAR(32) NOT NULL,
    anchor_type VARCHAR(32) NOT NULL,
    location_label VARCHAR(255) NOT NULL,
    page_number INT,
    paragraph_index INT,
    heading_level INT,
    slide_number INT,
    block_index INT,
    timestamp_start_ms BIGINT,
    timestamp_end_ms BIGINT,
    snippet VARCHAR(1024) NOT NULL,
    score DOUBLE,
    content_text TEXT,
    keywords VARCHAR(1024),
    speaker VARCHAR(128),
    ocr_confidence DOUBLE,
    metadata_language VARCHAR(32),
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_fragment_project FOREIGN KEY (project_id) REFERENCES projects(id),
    CONSTRAINT fk_fragment_material FOREIGN KEY (material_id) REFERENCES materials(id)
);

CREATE INDEX idx_fragment_project ON fragments(project_id);
CREATE INDEX idx_fragment_material ON fragments(material_id);

CREATE TABLE IF NOT EXISTS transcription_sessions (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    title VARCHAR(255),
    status VARCHAR(32) NOT NULL,
    language VARCHAR(32) NOT NULL,
    audio_format VARCHAR(32) NOT NULL,
    sample_rate INT NOT NULL,
    enable_timestamps BOOLEAN NOT NULL,
    enable_punctuation BOOLEAN NOT NULL,
    enable_vad BOOLEAN NOT NULL,
    hot_words VARCHAR(1024),
    protocol VARCHAR(32),
    endpoint VARCHAR(255),
    session_token VARCHAR(255),
    token_expires_at TIMESTAMP,
    segment_count INT,
    character_count INT,
    created_at TIMESTAMP NOT NULL,
    started_at TIMESTAMP,
    ended_at TIMESTAMP,
    CONSTRAINT fk_transcription_project FOREIGN KEY (project_id) REFERENCES projects(id)
);

CREATE INDEX idx_transcription_project ON transcription_sessions(project_id);

CREATE TABLE IF NOT EXISTS transcript_segments (
    id VARCHAR(64) PRIMARY KEY,
    session_id VARCHAR(64) NOT NULL,
    sequence_no INT NOT NULL,
    start_ms BIGINT NOT NULL,
    end_ms BIGINT NOT NULL,
    text TEXT NOT NULL,
    is_final BOOLEAN NOT NULL,
    confidence DOUBLE,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_segment_session FOREIGN KEY (session_id) REFERENCES transcription_sessions(id)
);

CREATE INDEX idx_segment_session ON transcript_segments(session_id);
