ALTER TABLE projects
    ADD COLUMN visibility VARCHAR(32) NOT NULL DEFAULT 'PRIVATE';

UPDATE users
SET email = LOWER(email)
WHERE email IS NOT NULL;

CREATE UNIQUE INDEX uk_users_email ON users(email);
CREATE INDEX idx_project_visibility ON projects(visibility);
