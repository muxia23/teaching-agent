CREATE TABLE IF NOT EXISTS artifact_preferences (
    project_id VARCHAR(64) NOT NULL,
    family VARCHAR(32) NOT NULL,
    artifact_id VARCHAR(64) NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    PRIMARY KEY (project_id, family),
    CONSTRAINT fk_artifact_pref_project FOREIGN KEY (project_id) REFERENCES projects(id),
    CONSTRAINT fk_artifact_pref_artifact FOREIGN KEY (artifact_id) REFERENCES artifacts(id) ON DELETE CASCADE
);

CREATE INDEX idx_artifact_pref_artifact ON artifact_preferences(artifact_id);
