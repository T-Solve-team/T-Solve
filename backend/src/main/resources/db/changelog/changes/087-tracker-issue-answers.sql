--liquibase formatted sql

--changeset tracker:087-tracker-issue-answers
-- KAN-543 (STORY-011, STORY-017): the Reporter's answer links and what the suggestion job now stores.
-- reporter_answer keeps its values: Solved is stored as 'YES' and Not solved as 'NO' (ck_suggestion_answer unchanged),
-- because dashboard-audit (DA4) and triage already read YES / NO. Only SHA-256 hashes of the answer tokens are stored
-- (AC-017.5); one pair of tokens per Issue. Key per the tenant-table convention (platform AC-001.20, AC-001.23).
ALTER TABLE suggestion_result
    ADD COLUMN asked_before      BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN reporter_email    VARCHAR(320),
    ADD COLUMN best_ticket_scope VARCHAR(20),
    ADD COLUMN answered_at       TIMESTAMPTZ,
    ADD COLUMN reason_at         TIMESTAMPTZ;

CREATE INDEX idx_suggestion_reporter_email ON suggestion_result (lower(reporter_email))
    WHERE reporter_email IS NOT NULL;

CREATE TABLE issue_answer_token (
    issue_answer_token_id UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    suggestion_id         UUID        NOT NULL REFERENCES suggestion_result (suggestion_id) ON DELETE CASCADE,
    kind                  VARCHAR(12) NOT NULL,
    token_hash            VARCHAR(64) NOT NULL,
    created_at            TIMESTAMPTZ NOT NULL,
    used_at               TIMESTAMPTZ,
    expired_at            TIMESTAMPTZ,
    CONSTRAINT ck_issue_answer_token_kind CHECK (kind IN ('SOLVED', 'NOT_SOLVED')),
    CONSTRAINT uq_issue_answer_token_hash UNIQUE (token_hash),
    CONSTRAINT uq_issue_answer_token_kind UNIQUE (suggestion_id, kind)
);
--rollback DROP TABLE issue_answer_token;
--rollback DROP INDEX idx_suggestion_reporter_email;
--rollback ALTER TABLE suggestion_result DROP COLUMN reason_at, DROP COLUMN answered_at, DROP COLUMN best_ticket_scope, DROP COLUMN reporter_email, DROP COLUMN asked_before;
