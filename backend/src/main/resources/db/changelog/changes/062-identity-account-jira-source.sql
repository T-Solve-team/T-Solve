--liquibase formatted sql

--changeset identity:062-identity-account-jira-source
ALTER TABLE app_user
    ADD COLUMN source VARCHAR(7) NOT NULL DEFAULT 'T_SOLVE' CHECK (source IN ('T_SOLVE', 'JIRA')),
    ADD COLUMN deactivation_reason VARCHAR(17) CHECK (deactivation_reason IN ('ADMIN', 'REMOVED_FROM_JIRA')),
    ADD COLUMN department_conflict BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE app_user SET deactivation_reason = 'ADMIN' WHERE status = 'DEACTIVATED';

--rollback ALTER TABLE app_user DROP COLUMN department_conflict, DROP COLUMN deactivation_reason, DROP COLUMN source;
