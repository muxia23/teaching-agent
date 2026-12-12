-- Lesson plans and quizzes are no longer generated; remove their records.
-- Stored files are left in object storage and are no longer referenced.
DELETE FROM artifact_preferences WHERE family IN ('LESSON_PLAN', 'QUIZ');

DELETE FROM artifacts
WHERE artifact_type IN ('LESSON_PLAN_DOCX', 'LESSON_PLAN_HTML', 'QUIZ_DOCX', 'QUIZ_HTML')
   OR generation_job_id IN (
        SELECT id FROM generation_jobs
        WHERE output_type IN ('LESSON_PLAN', 'QUIZ') OR job_type IN ('LESSON_PLAN', 'QUIZ')
   );

DELETE FROM generation_sources
WHERE source_type IN ('LESSON_PLAN_HTML', 'LESSON_PLAN_XHTML')
   OR generation_job_id IN (
        SELECT id FROM generation_jobs
        WHERE output_type IN ('LESSON_PLAN', 'QUIZ') OR job_type IN ('LESSON_PLAN', 'QUIZ')
   );

DELETE FROM generation_job_fragments
WHERE generation_job_id IN (
        SELECT id FROM generation_jobs
        WHERE output_type IN ('LESSON_PLAN', 'QUIZ') OR job_type IN ('LESSON_PLAN', 'QUIZ')
   );

DELETE FROM generation_jobs
WHERE output_type IN ('LESSON_PLAN', 'QUIZ') OR job_type IN ('LESSON_PLAN', 'QUIZ');
