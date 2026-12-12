ALTER TABLE transcription_sessions ADD COLUMN source_material_id VARCHAR(64);
ALTER TABLE transcription_sessions ADD COLUMN parse_job_id VARCHAR(64);

ALTER TABLE transcript_segments ADD COLUMN source_material_id VARCHAR(64);
ALTER TABLE transcript_segments ADD COLUMN parse_job_id VARCHAR(64);

CREATE INDEX idx_transcription_source_material ON transcription_sessions(source_material_id);
CREATE INDEX idx_transcription_parse_job ON transcription_sessions(parse_job_id);
CREATE INDEX idx_transcript_segment_source_material ON transcript_segments(source_material_id);
CREATE INDEX idx_transcript_segment_parse_job ON transcript_segments(parse_job_id);
