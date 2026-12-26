--liquibase formatted sql

--changeset ticket:095-audit-solution-submitted
-- BUG-636, dashboard-audit AC-002.18: submitting a Solution in Jira is recorded as SOLUTION_SUBMITTED. The log is
-- append-only, so a rollback keeps the entries written meanwhile: its NOT VALID constraint checks new ones only.
ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN (
    'APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE',
    'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE',
    'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_VERSION_CHANGE',
    'UPDATE_ASSIGNED', 'SOLUTION_SUBMITTED', 'WORKSPACE_RESTORED'
));

--rollback ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
--rollback ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN ('APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE', 'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE', 'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_VERSION_CHANGE', 'UPDATE_ASSIGNED', 'WORKSPACE_RESTORED')) NOT VALID;
