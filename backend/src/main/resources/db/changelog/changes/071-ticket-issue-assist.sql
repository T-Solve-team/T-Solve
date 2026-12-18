--liquibase formatted sql

--changeset ticket:071-ticket-issue-assist
-- KAN-537 / KAN-514: Solution scope, version chains, Draft / Needs update statuses, ticket_report, new decisions and audit action.

ALTER TABLE ticket ADD COLUMN solution_scope VARCHAR(20) NOT NULL DEFAULT 'DEPARTMENT';
ALTER TABLE ticket ADD CONSTRAINT ck_ticket_solution_scope
    CHECK (solution_scope IN ('DEPARTMENT', 'COMPANY', 'PROJECT'));

ALTER TABLE ticket ADD COLUMN version INT NOT NULL DEFAULT 1;
ALTER TABLE ticket ADD CONSTRAINT ck_ticket_version CHECK (version >= 1);

ALTER TABLE ticket ADD COLUMN replaces_ticket_id UUID REFERENCES ticket (ticket_id);
ALTER TABLE ticket ADD COLUMN update_assignee_id UUID;

ALTER TABLE ticket ALTER COLUMN root_cause DROP NOT NULL;
ALTER TABLE ticket ALTER COLUMN resolution_steps DROP NOT NULL;
ALTER TABLE ticket ADD CONSTRAINT ck_ticket_required_sections
    CHECK (status = 'DRAFT' OR (root_cause IS NOT NULL AND resolution_steps IS NOT NULL));

ALTER TABLE ticket ADD CONSTRAINT ck_ticket_status CHECK (status IN (
    'DRAFT', 'PENDING_REVIEW', 'PUBLISHED', 'REJECTED', 'CHANGES_REQUESTED', 'UNPUBLISHED', 'EXPIRED', 'NEEDS_UPDATE'
));
ALTER TABLE ticket ADD CONSTRAINT ck_ticket_source CHECK (source IN (
    'SOLUTION_FORM', 'JIRA_IMPORT', 'CSV', 'MANUAL', 'UPDATE'
));

ALTER TABLE ticket DROP CONSTRAINT uq_ticket_ticket_id;
ALTER TABLE ticket ADD CONSTRAINT uq_ticket_ticket_id_version UNIQUE (source_ticket_id, version);

CREATE UNIQUE INDEX uq_ticket_open_version
    ON ticket (replaces_ticket_id)
    WHERE status IN ('DRAFT', 'PENDING_REVIEW', 'CHANGES_REQUESTED', 'EXPIRED') AND replaces_ticket_id IS NOT NULL;

ALTER TABLE import_preview_row ADD COLUMN has_security_level BOOLEAN NOT NULL DEFAULT false;

CREATE TABLE ticket_report (
    ticket_report_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_id        UUID          NOT NULL REFERENCES ticket (ticket_id),
    reporter_id      UUID          NOT NULL,
    reason           VARCHAR(1000) NOT NULL,
    reported_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_ticket_report_ticket ON ticket_report (ticket_id);

ALTER TABLE ticket_decision DROP CONSTRAINT ck_ticket_decision;
ALTER TABLE ticket_decision ADD CONSTRAINT ck_ticket_decision CHECK (decision IN (
    'APPROVED', 'REJECTED', 'CHANGES_REQUESTED', 'SEND_BACK', 'UNPUBLISH', 'REPUBLISH',
    'NEEDS_UPDATE', 'STILL_RIGHT'
));

ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN (
    'APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE',
    'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE',
    'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_UPDATE'
));

--rollback ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
--rollback ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN ('APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE', 'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE', 'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE'));
--rollback ALTER TABLE ticket_decision DROP CONSTRAINT ck_ticket_decision;
--rollback ALTER TABLE ticket_decision ADD CONSTRAINT ck_ticket_decision CHECK (decision IN ('APPROVED', 'REJECTED', 'CHANGES_REQUESTED', 'SEND_BACK', 'UNPUBLISH', 'REPUBLISH'));
--rollback DROP TABLE ticket_report;
--rollback ALTER TABLE import_preview_row DROP COLUMN has_security_level;
--rollback DROP INDEX uq_ticket_open_version;
--rollback ALTER TABLE ticket DROP CONSTRAINT uq_ticket_ticket_id_version;
--rollback ALTER TABLE ticket ADD CONSTRAINT uq_ticket_ticket_id UNIQUE (source_ticket_id);
--rollback ALTER TABLE ticket DROP CONSTRAINT ck_ticket_source;
--rollback ALTER TABLE ticket DROP CONSTRAINT ck_ticket_status;
--rollback ALTER TABLE ticket DROP CONSTRAINT ck_ticket_required_sections;
--rollback ALTER TABLE ticket ALTER COLUMN resolution_steps SET NOT NULL;
--rollback ALTER TABLE ticket ALTER COLUMN root_cause SET NOT NULL;
--rollback ALTER TABLE ticket DROP COLUMN update_assignee_id;
--rollback ALTER TABLE ticket DROP COLUMN replaces_ticket_id;
--rollback ALTER TABLE ticket DROP CONSTRAINT ck_ticket_version;
--rollback ALTER TABLE ticket DROP COLUMN version;
--rollback ALTER TABLE ticket DROP CONSTRAINT ck_ticket_solution_scope;
--rollback ALTER TABLE ticket DROP COLUMN solution_scope;
