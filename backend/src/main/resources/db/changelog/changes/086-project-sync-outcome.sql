--liquibase formatted sql

--changeset project:086-project-sync-outcome
-- End times of the last Department pass that decided every Department and of the last one that ended as AC-015.4
-- (AC-015.10). One row at most per Workspace database; no Project data, email or Jira response.
CREATE TABLE project_sync_outcome (
    id SMALLINT PRIMARY KEY DEFAULT 1,
    last_success_at TIMESTAMPTZ,
    last_failure_at TIMESTAMPTZ,
    CONSTRAINT ck_project_sync_outcome_single_row CHECK (id = 1)
);
--rollback DROP TABLE project_sync_outcome;
