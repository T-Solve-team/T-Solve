--liquibase formatted sql

--changeset identity:065-identity-jira-sync-run
CREATE TABLE jira_sync_run (
    jira_sync_run_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    status VARCHAR(10) NOT NULL DEFAULT 'QUEUED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    enqueued BOOLEAN NOT NULL DEFAULT false,
    attempt_id UUID,
    jira_status_code INTEGER,
    created INTEGER NOT NULL DEFAULT 0,
    updated INTEGER NOT NULL DEFAULT 0,
    deactivated INTEGER NOT NULL DEFAULT 0,
    reactivated INTEGER NOT NULL DEFAULT 0,
    skipped JSONB NOT NULL DEFAULT '[]',
    warnings JSONB NOT NULL DEFAULT '[]',
    CONSTRAINT ck_jira_sync_run_status CHECK (
        (status = 'QUEUED' AND started_at IS NULL AND finished_at IS NULL AND attempt_id IS NULL) OR
        (status = 'RUNNING' AND started_at IS NOT NULL AND finished_at IS NULL AND attempt_id IS NOT NULL) OR
        (status IN ('SUCCEEDED', 'FAILED') AND started_at IS NOT NULL AND finished_at IS NOT NULL AND attempt_id IS NULL)
    )
);
CREATE UNIQUE INDEX uq_jira_sync_run_in_flight ON jira_sync_run ((true)) WHERE status IN ('QUEUED', 'RUNNING');
CREATE INDEX idx_jira_sync_run_latest ON jira_sync_run (started_at DESC, created_at DESC) WHERE started_at IS NOT NULL;
CREATE INDEX idx_jira_sync_run_outcomes ON jira_sync_run (status, finished_at DESC) WHERE finished_at IS NOT NULL;

--rollback DROP TABLE jira_sync_run;
