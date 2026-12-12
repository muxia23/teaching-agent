-- Each semester course keeps its shared materials in one hidden project, searched by all 16 lessons.
ALTER TABLE semester_courses ADD COLUMN library_project_id VARCHAR(64) NULL;
ALTER TABLE semester_courses ADD CONSTRAINT fk_semester_course_library
    FOREIGN KEY (library_project_id) REFERENCES projects(id);
ALTER TABLE semester_courses ADD CONSTRAINT uk_semester_course_library UNIQUE (library_project_id);
