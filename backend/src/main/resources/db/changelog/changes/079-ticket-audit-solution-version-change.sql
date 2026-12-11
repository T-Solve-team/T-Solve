--liquibase formatted sql

--changeset ticket:079-ticket-audit-solution-version-change
-- AC-013.17, U6: the audit action of Update Solution is SOLUTION_VERSION_CHANGE with its step in details.step
-- (CREATE, SAVE, SUBMIT, ABANDON); existing rows are relabelled, START becoming CREATE. The append-only trigger of 018
-- is off only for this one relabel, in this changeset's transaction; nothing else in an entry changes.
ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN (
    'APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE',
    'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE',
    'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_UPDATE',
    'SOLUTION_VERSION_CHANGE', 'ASSIGN_UPDATE', 'WORKSPACE_RESTORED'
));
ALTER TABLE audit_log_entry DISABLE TRIGGER audit_log_entry_no_update_delete;
UPDATE audit_log_entry
SET action = 'SOLUTION_VERSION_CHANGE',
    details = CASE
        WHEN details->'operation' IS NULL THEN details
        ELSE (details - 'operation') || jsonb_build_object(
            'step',
            CASE details->>'operation' WHEN 'START' THEN 'CREATE' ELSE details->>'operation' END)
    END
WHERE action = 'SOLUTION_UPDATE';
ALTER TABLE audit_log_entry ENABLE TRIGGER audit_log_entry_no_update_delete;
ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN (
    'APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE',
    'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE',
    'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_VERSION_CHANGE',
    'ASSIGN_UPDATE', 'WORKSPACE_RESTORED'
));

--rollback ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
--rollback ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN ('APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE', 'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE', 'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_UPDATE', 'SOLUTION_VERSION_CHANGE', 'ASSIGN_UPDATE', 'WORKSPACE_RESTORED'));
--rollback ALTER TABLE audit_log_entry DISABLE TRIGGER audit_log_entry_no_update_delete;
--rollback UPDATE audit_log_entry SET action = 'SOLUTION_UPDATE', details = CASE WHEN details->'step' IS NULL THEN details ELSE (details - 'step') || jsonb_build_object('operation', CASE details->>'step' WHEN 'CREATE' THEN 'START' ELSE details->>'step' END) END WHERE action = 'SOLUTION_VERSION_CHANGE';
--rollback ALTER TABLE audit_log_entry ENABLE TRIGGER audit_log_entry_no_update_delete;
--rollback ALTER TABLE audit_log_entry DROP CONSTRAINT ck_audit_log_entry_action;
--rollback ALTER TABLE audit_log_entry ADD CONSTRAINT ck_audit_log_entry_action CHECK (action IN ('APPROVE', 'REJECT', 'REQUEST_CHANGES', 'PUBLISH', 'UNPUBLISH', 'IMPORT', 'DELETE', 'ROLE_CHANGE', 'PERMISSION_CHANGE', 'TRACKER_CONFIGURATION_CHANGE', 'DEPARTMENT_CHANGE', 'PROJECT_MEMBER_CHANGE', 'FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'SOLUTION_UPDATE', 'ASSIGN_UPDATE', 'WORKSPACE_RESTORED'));
