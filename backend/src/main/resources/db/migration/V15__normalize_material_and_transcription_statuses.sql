UPDATE materials
SET parse_status = CASE
    WHEN parse_status = 'NOT_STARTED' THEN 'UPLOADED'
    WHEN parse_status IN ('PENDING', 'RUNNING') THEN 'PARSING'
    WHEN parse_status = 'SUCCEEDED' THEN 'PARSED'
    ELSE parse_status
END
WHERE parse_status IN ('NOT_STARTED', 'PENDING', 'RUNNING', 'SUCCEEDED');

UPDATE transcription_sessions
SET status = CASE
    WHEN status = 'PENDING' THEN 'CREATED'
    WHEN status = 'SUCCEEDED' THEN 'COMPLETED'
    ELSE status
END
WHERE status IN ('PENDING', 'SUCCEEDED');
