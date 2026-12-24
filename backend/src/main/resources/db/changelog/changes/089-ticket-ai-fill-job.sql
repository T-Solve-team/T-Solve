--liquibase formatted sql

--changeset ticket:089-ticket-ai-fill-job
-- The AI fill jobs that have not ended (AC-018.17); updated_at is the last progress. No foreign key on run_id:
-- the preview can be deleted or started again before its job ends.
CREATE TABLE ai_fill_job (
    ai_fill_job_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    run_id         UUID        NOT NULL UNIQUE,
    updated_at     TIMESTAMPTZ NOT NULL
);

--rollback DROP TABLE ai_fill_job;
