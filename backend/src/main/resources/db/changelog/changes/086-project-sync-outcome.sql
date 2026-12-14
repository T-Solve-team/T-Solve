--liquibase formatted sql

--changeset project:086-project-sync-outcome
-- End times of the last Department pass that decided every Department and of the last one that ended as AC-015.4
-- (AC-015.10). One row at most per Workspace database (the unique index on a constant); no Project data, email or
-- Jira response. Key per the tenant-table convention (platform AC-001.20, AC-001.23).
CREATE TABLE project_sync_outcome (
    project_sync_outcome_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    last_success_at TIMESTAMPTZ,
    last_failure_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX ux_project_sync_outcome_single_row ON project_sync_outcome ((true));
--rollback DROP TABLE project_sync_outcome;
