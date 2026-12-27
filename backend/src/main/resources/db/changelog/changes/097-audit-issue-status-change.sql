--liquibase formatted sql

--changeset tracker:097-audit-issue-status-change
-- Tracker AC-024.11: a Jira status changed on My Tickets is recorded as ISSUE_STATUS_CHANGE. The log is append-only,
-- so a rollback keeps the entries written meanwhile: its NOT VALID constraint checks new ones only.
ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN (
    'APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE',
    'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE',
    'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_VERSION_CHANGE',
    'UPDATE_ASSIGNED', 'SOLUTION_SUBMITTED', 'ISSUE_STATUS_CHANGE', 'WORKSPACE_RESTORED'
));

--rollback ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
--rollback ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN ('APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE', 'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE', 'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_VERSION_CHANGE', 'UPDATE_ASSIGNED', 'SOLUTION_SUBMITTED', 'WORKSPACE_RESTORED')) NOT VALID;
