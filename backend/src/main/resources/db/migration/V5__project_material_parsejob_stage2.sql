SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_NAME = 'materials' AND COLUMN_NAME = 'uploaded_by';
ALTER TABLE materials ADD COLUMN uploaded_by VARCHAR(64);

SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_NAME = 'materials' AND COLUMN_NAME = 'material_type';
ALTER TABLE materials ADD COLUMN material_type VARCHAR(32);

SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_NAME = 'materials' AND COLUMN_NAME = 'file_name';
ALTER TABLE materials ADD COLUMN file_name VARCHAR(255);

SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_NAME = 'materials' AND COLUMN_NAME = 'storage_provider';
ALTER TABLE materials ADD COLUMN storage_provider VARCHAR(32);

UPDATE materials
SET material_type = COALESCE(material_type, file_type),
    file_name = COALESCE(file_name, original_file_name),
    storage_provider = COALESCE(storage_provider, 'stub')
WHERE material_type IS NULL OR file_name IS NULL OR storage_provider IS NULL;

SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_NAME = 'parse_jobs' AND COLUMN_NAME = 'material_id';
ALTER TABLE parse_jobs ADD COLUMN material_id VARCHAR(64);

SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_NAME = 'parse_jobs' AND COLUMN_NAME = 'job_type';
ALTER TABLE parse_jobs ADD COLUMN job_type VARCHAR(64);

SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_NAME = 'parse_jobs' AND COLUMN_NAME = 'created_by';
ALTER TABLE parse_jobs ADD COLUMN created_by VARCHAR(64);

SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_NAME = 'parse_jobs' AND COLUMN_NAME = 'result_summary';
ALTER TABLE parse_jobs ADD COLUMN result_summary VARCHAR(1024);

SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_NAME = 'parse_jobs' AND COLUMN_NAME = 'updated_at';
ALTER TABLE parse_jobs ADD COLUMN updated_at TIMESTAMP;

UPDATE parse_jobs
SET material_id = COALESCE(material_id, CASE
        WHEN material_ids IS NULL THEN NULL
        WHEN LOCATE(',', material_ids) > 0 THEN SUBSTRING(material_ids, 1, LOCATE(',', material_ids) - 1)
        ELSE material_ids
    END),
    job_type = COALESCE(job_type, 'MATERIAL_PARSE'),
    result_summary = COALESCE(result_summary, 'legacy'),
    updated_at = COALESCE(updated_at, created_at)
WHERE material_id IS NULL OR job_type IS NULL OR result_summary IS NULL OR updated_at IS NULL;
