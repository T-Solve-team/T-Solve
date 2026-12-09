--liquibase formatted sql

--changeset identity:064-identity-project-handover-pending
CREATE TABLE project_handover_pending (
    project_handover_pending_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES project (public_id),
    previous_account_id UUID NOT NULL REFERENCES app_user (id),
    run_id UUID NOT NULL,
    recipient_account_ids UUID[],
    project_key VARCHAR(20),
    department_name VARCHAR(100),
    notification_text TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    event_at TIMESTAMPTZ,
    UNIQUE (project_id, previous_account_id, run_id)
);
CREATE INDEX idx_project_handover_previous_account ON project_handover_pending (previous_account_id);

--rollback DROP TABLE project_handover_pending;
