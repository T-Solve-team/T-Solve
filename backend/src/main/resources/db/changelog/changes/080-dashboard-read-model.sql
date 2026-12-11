--liquibase formatted sql

--changeset analytics:080-dashboard-read-model
CREATE TABLE dashboard_issue (
    dashboard_issue_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    issue_key VARCHAR(50) NOT NULL UNIQUE,
    project_id UUID NOT NULL REFERENCES project (public_id),
    created_at TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    reporter_account_id VARCHAR(128),
    -- The Dashboard shows the last complete refresh even when individual Projects have newer rows.
    published_project_id UUID REFERENCES project (public_id),
    published_created_at TIMESTAMPTZ,
    published_resolved_at TIMESTAMPTZ
);
CREATE INDEX idx_dashboard_issue_project ON dashboard_issue (project_id);
CREATE INDEX idx_dashboard_issue_published_resolved ON dashboard_issue (published_project_id, published_resolved_at);
CREATE INDEX idx_dashboard_issue_reporter_created ON dashboard_issue (reporter_account_id, created_at);

CREATE TABLE dashboard_chatbot_day (
    dashboard_chatbot_day_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    day DATE NOT NULL,
    department_id BIGINT REFERENCES department (department_id),
    conversations BIGINT NOT NULL CHECK (conversations >= 0),
    deflected BIGINT NOT NULL CHECK (deflected BETWEEN 0 AND conversations),
    UNIQUE NULLS NOT DISTINCT (day, department_id)
);

CREATE TABLE dashboard_job_run (
    dashboard_job_run_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID REFERENCES project (public_id),
    started_at TIMESTAMPTZ NOT NULL,
    succeeded BOOLEAN NOT NULL
);
CREATE INDEX idx_dashboard_job_run_project_started ON dashboard_job_run (project_id, started_at DESC);

--rollback DROP TABLE dashboard_job_run;
--rollback DROP TABLE dashboard_chatbot_day;
--rollback DROP TABLE dashboard_issue;
