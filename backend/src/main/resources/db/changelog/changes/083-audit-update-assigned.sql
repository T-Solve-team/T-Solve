--liquibase formatted sql

--changeset ticket:083-audit-update-assigned
-- BUG-461, ticket-review AC-018.2, dashboard-audit AC-002.17: the audit action of assigning an update of a Needs
-- update Solution is UPDATE_ASSIGNED; existing ASSIGN_UPDATE rows are relabelled. The append-only trigger of 018 is
-- off only for this relabel, in this changeset's transaction; nothing else in an entry changes.
ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN (
    'APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE',
    'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE',
    'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_VERSION_CHANGE',
    'ASSIGN_UPDATE', 'UPDATE_ASSIGNED', 'WORKSPACE_RESTORED'
));
ALTER TABLE audit_log_entry DISABLE TRIGGER audit_log_entry_no_update_delete;
UPDATE audit_log_entry
SET action = 'UPDATE_ASSIGNED'
WHERE action = 'ASSIGN_UPDATE';
ALTER TABLE audit_log_entry ENABLE TRIGGER audit_log_entry_no_update_delete;
ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN (
    'APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE',
    'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE',
    'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_VERSION_CHANGE',
    'UPDATE_ASSIGNED', 'WORKSPACE_RESTORED'
));

--rollback ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
--rollback ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN ('APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE', 'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE', 'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_VERSION_CHANGE', 'ASSIGN_UPDATE', 'UPDATE_ASSIGNED', 'WORKSPACE_RESTORED'));
--rollback ALTER TABLE audit_log_entry DISABLE TRIGGER audit_log_entry_no_update_delete;
--rollback UPDATE audit_log_entry SET action = 'ASSIGN_UPDATE' WHERE action = 'UPDATE_ASSIGNED';
--rollback ALTER TABLE audit_log_entry ENABLE TRIGGER audit_log_entry_no_update_delete;
--rollback ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
--rollback ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN ('APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE', 'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE', 'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_VERSION_CHANGE', 'ASSIGN_UPDATE', 'WORKSPACE_RESTORED'));
