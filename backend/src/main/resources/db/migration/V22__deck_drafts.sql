-- Unsaved slide edits of a lesson: one draft per lesson, saved as a slides version only when the teacher asks.
CREATE TABLE IF NOT EXISTS deck_drafts (
    project_id VARCHAR(64) NOT NULL,
    base_artifact_id VARCHAR(64) NOT NULL,
    change_count INT NOT NULL,
    steps TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    PRIMARY KEY (project_id),
    CONSTRAINT fk_deck_draft_project FOREIGN KEY (project_id) REFERENCES projects(id),
    CONSTRAINT fk_deck_draft_artifact FOREIGN KEY (base_artifact_id) REFERENCES artifacts(id) ON DELETE CASCADE
);
