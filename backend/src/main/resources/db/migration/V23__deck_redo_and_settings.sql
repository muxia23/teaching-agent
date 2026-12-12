-- Undone steps stay at the end of deck_drafts.steps so they can be redone.
ALTER TABLE deck_drafts ADD COLUMN undone_count INT NOT NULL DEFAULT 0;

-- Each teacher's slide-editing choices per lesson.
CREATE TABLE IF NOT EXISTS deck_settings (
    project_id VARCHAR(64) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    auto_save BOOLEAN NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    PRIMARY KEY (project_id, user_id),
    CONSTRAINT fk_deck_settings_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE
);
