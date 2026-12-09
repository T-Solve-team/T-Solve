--liquibase formatted sql

--changeset knowledge-gap:076-knowledge-gap
CREATE TABLE knowledge_gap_topic (
    knowledge_gap_topic_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    department_id       UUID NULL,
    title               VARCHAR(120) NOT NULL,
    centre              vector(1024) NOT NULL,
    status              VARCHAR(10) NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    signal_count        INTEGER NOT NULL CHECK (signal_count >= 1),
    last_signal_at      TIMESTAMPTZ NOT NULL,
    assignee_id         UUID NULL,
    due_date            DATE NULL,
    assigned_by         UUID NULL,
    assigned_at         TIMESTAMPTZ NULL,
    closed_at           TIMESTAMPTZ NULL,
    closed_by           UUID NULL,
    link_type           VARCHAR(10) NULL CHECK (link_type IN ('SOLUTION', 'WIKI_PAGE')),
    link_id             UUID NULL,
    link_title          TEXT NULL,
    reopened_at         TIMESTAMPTZ NULL,
    previous_link_type  VARCHAR(10) NULL CHECK (previous_link_type IN ('SOLUTION', 'WIKI_PAGE')),
    previous_link_id    UUID NULL,
    previous_link_title TEXT NULL,
    created_at          TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_knowledge_gap_topic_department ON knowledge_gap_topic (department_id, status);
CREATE INDEX idx_knowledge_gap_topic_assignee ON knowledge_gap_topic (assignee_id) WHERE assignee_id IS NOT NULL;

CREATE TABLE knowledge_gap_signal (
    knowledge_gap_signal_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    kind          VARCHAR(20) NOT NULL CHECK (kind IN ('CHATBOT_WEB', 'CHATBOT_JIRA_APP', 'ISSUE')),
    source_group  VARCHAR(10) GENERATED ALWAYS AS (CASE WHEN kind = 'ISSUE' THEN 'ISSUE' ELSE 'CHATBOT' END) STORED,
    source_ref    TEXT NOT NULL,
    department_id UUID NULL,
    project_id    UUID NULL,
    text          TEXT NOT NULL,
    vector        vector(1024) NOT NULL,
    occurred_at   TIMESTAMPTZ NOT NULL,
    received_at   TIMESTAMPTZ NOT NULL,
    topic_id      UUID NULL REFERENCES knowledge_gap_topic (knowledge_gap_topic_id),
    CONSTRAINT uq_knowledge_gap_signal_source UNIQUE (source_group, source_ref)
);
CREATE INDEX idx_knowledge_gap_signal_topic_occurred ON knowledge_gap_signal (topic_id, occurred_at DESC);

--rollback DROP TABLE knowledge_gap_signal; DROP TABLE knowledge_gap_topic;
