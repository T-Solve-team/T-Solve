--liquibase formatted sql

--changeset ticket:078-ticket-solution-use
CREATE TABLE solution_use (
    solution_use_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    issue_key       VARCHAR(50) NOT NULL,
    ticket_id       UUID        NOT NULL REFERENCES ticket (ticket_id),
    account_id      UUID,
    used_at         TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_solution_use_issue_key UNIQUE (issue_key)
);
CREATE INDEX idx_solution_use_ticket ON solution_use (ticket_id);

--rollback DROP TABLE solution_use;
