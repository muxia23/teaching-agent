CREATE TABLE IF NOT EXISTS organizations (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    type VARCHAR(32) NOT NULL,
    description TEXT,
    owner_user_id VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_organization_owner FOREIGN KEY (owner_user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS organization_members (
    organization_id VARCHAR(64) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    role VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    PRIMARY KEY (organization_id, user_id),
    CONSTRAINT fk_org_member_organization FOREIGN KEY (organization_id) REFERENCES organizations(id),
    CONSTRAINT fk_org_member_user FOREIGN KEY (user_id) REFERENCES users(id)
);

ALTER TABLE projects
    ADD COLUMN organization_id VARCHAR(64);

ALTER TABLE projects
    ADD CONSTRAINT fk_project_organization FOREIGN KEY (organization_id) REFERENCES organizations(id);

CREATE INDEX idx_organization_owner ON organizations(owner_user_id);
CREATE INDEX idx_org_member_user ON organization_members(user_id);
CREATE INDEX idx_project_organization ON projects(organization_id);
CREATE INDEX idx_project_org_visibility ON projects(organization_id, visibility);
