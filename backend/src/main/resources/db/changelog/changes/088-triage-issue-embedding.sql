--liquibase formatted sql

--changeset triage:088-triage-issue-embedding
CREATE TABLE issue_embedding (
    issue_embedding_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    jira_issue_key VARCHAR(255) NOT NULL,
    project_id UUID NOT NULL REFERENCES project (public_id),
    embedding vector(1024) NOT NULL,
    is_open BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_issue_embedding_issue UNIQUE (jira_issue_key)
);

CREATE INDEX ix_issue_embedding_open ON issue_embedding (project_id) WHERE is_open;

--rollback DROP TABLE issue_embedding;
