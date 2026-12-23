--liquibase formatted sql

--changeset project:092-project-assist-history
-- When Issue Assist was first turned on for a Project, and every change of its confidence threshold (AC-022.8,
-- AC-022.9). A Project that already runs Issue Assist starts its history now. Key per the tenant-table convention
-- (platform AC-001.20, AC-001.23).
ALTER TABLE project ADD COLUMN assist_first_enabled_at TIMESTAMPTZ;

UPDATE project SET assist_first_enabled_at = now() WHERE status = 'ACTIVE' AND assist_enabled;

CREATE TABLE project_threshold_change (
    project_threshold_change_id UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id                  UUID        NOT NULL REFERENCES project (public_id) ON DELETE CASCADE,
    changed_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    old_value                   NUMERIC(3,2),
    new_value                   NUMERIC(3,2)
);
CREATE INDEX idx_project_threshold_change_project_time ON project_threshold_change (project_id, changed_at);

--rollback DROP TABLE project_threshold_change;
--rollback ALTER TABLE project DROP COLUMN assist_first_enabled_at;
