--liquibase formatted sql

--changeset triage:074-triage-suggestion-wrong-mark
-- STORY-008 (AC-008.1, T6): one wrong mark per Ticket source of a suggestion, per Resolver. ticket_id is the
-- Ticket's public_id with no foreign key: the Ticket belongs to ticket-repository and a later version keeps its own row.
CREATE TABLE suggestion_wrong_mark (
    suggestion_wrong_mark_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    jira_issue_key VARCHAR(255) NOT NULL,
    ticket_id UUID NOT NULL,
    marked_by UUID NOT NULL REFERENCES app_user (id),
    reason VARCHAR(20) NOT NULL,
    reason_text VARCHAR(500),
    marked_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_suggestion_wrong_mark_reason CHECK (reason IN ('NOT_RELEVANT', 'OUTDATED', 'INCORRECT', 'OTHER')),
    CONSTRAINT ck_suggestion_wrong_mark_text CHECK (reason <> 'OTHER' OR reason_text IS NOT NULL),
    CONSTRAINT uq_suggestion_wrong_mark UNIQUE (jira_issue_key, marked_by, ticket_id)
);
CREATE INDEX ix_suggestion_wrong_mark_ticket ON suggestion_wrong_mark (ticket_id, marked_at);
--rollback DROP TABLE suggestion_wrong_mark;
