ALTER TABLE interactive_resources ADD COLUMN launch_url VARCHAR(1024);
ALTER TABLE interactive_resources ADD COLUMN preview_url VARCHAR(1024);
ALTER TABLE interactive_resources ADD COLUMN cover_image_url VARCHAR(1024);
ALTER TABLE interactive_resources ADD COLUMN source_platform VARCHAR(32);
ALTER TABLE interactive_resources ADD COLUMN tags_json TEXT;
ALTER TABLE interactive_resources ADD COLUMN metadata_json TEXT;
ALTER TABLE interactive_resources ADD COLUMN created_by VARCHAR(64);

UPDATE interactive_resources
SET resource_type = 'H5P_GAME'
WHERE resource_type = 'H5P';

UPDATE interactive_resources
SET resource_type = 'RIVE_ANIMATION'
WHERE resource_type = 'RIVE';

UPDATE interactive_resources
SET launch_url = COALESCE(launch_url, access_url),
    cover_image_url = COALESCE(cover_image_url, cover_url),
    source_platform = COALESCE(
        source_platform,
        CASE
            WHEN resource_type = 'H5P_GAME' THEN 'H5P'
            WHEN resource_type = 'RIVE_ANIMATION' THEN 'RIVE'
            ELSE 'EXTERNAL'
        END
    ),
    created_by = COALESCE(created_by, 'system')
WHERE launch_url IS NULL
   OR cover_image_url IS NULL
   OR source_platform IS NULL
   OR created_by IS NULL;

CREATE INDEX idx_interactive_project_status ON interactive_resources(project_id, status);
CREATE INDEX idx_interactive_project_type ON interactive_resources(project_id, resource_type);
