ALTER TABLE interactive_resources ADD COLUMN preview_mode VARCHAR(32);
ALTER TABLE interactive_resources ADD COLUMN preview_supported BOOLEAN;
ALTER TABLE interactive_resources ADD COLUMN preview_aspect_ratio VARCHAR(32);
ALTER TABLE interactive_resources ADD COLUMN preview_title VARCHAR(255);
ALTER TABLE interactive_resources ADD COLUMN preview_description VARCHAR(1024);
ALTER TABLE interactive_resources ADD COLUMN embed_allowed BOOLEAN;
ALTER TABLE interactive_resources ADD COLUMN launch_in_new_tab BOOLEAN;
