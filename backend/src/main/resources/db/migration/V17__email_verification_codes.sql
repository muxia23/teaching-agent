CREATE TABLE IF NOT EXISTS email_verification_codes (
    id VARCHAR(64) PRIMARY KEY,
    email VARCHAR(128) NOT NULL,
    scene VARCHAR(32) NOT NULL,
    code_hash VARCHAR(255) NOT NULL,
    status VARCHAR(32) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    consumed_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_email_verification_email_scene_created
    ON email_verification_codes(email, scene, created_at);
