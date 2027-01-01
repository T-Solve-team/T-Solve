--liquibase formatted sql

--changeset project:100-project-issue-types
--comment: KAN-730 STORY-024: the Jira issue types Issue Assist handles; NULL is the default (no Epic, no Sub-task)
ALTER TABLE project
    ADD COLUMN issue_type_ids TEXT[],
    ADD CONSTRAINT ck_project_issue_type_ids CHECK (cardinality(issue_type_ids) > 0);

--rollback ALTER TABLE project DROP CONSTRAINT ck_project_issue_type_ids, DROP COLUMN issue_type_ids;
