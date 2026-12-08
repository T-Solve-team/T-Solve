--liquibase formatted sql

--changeset identity:061-identity-jira-mapping
CREATE TABLE jira_role_mapping (
    jira_role_mapping_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    jira_id TEXT NOT NULL UNIQUE,
    jira_name TEXT NOT NULL,
    project_role TEXT NOT NULL CHECK (project_role IN ('PROJECT_MANAGER', 'RESOLVER')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE jira_group_mapping (
    jira_group_mapping_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    jira_id TEXT NOT NULL UNIQUE,
    jira_name TEXT NOT NULL,
    department_id BIGINT NOT NULL REFERENCES department (department_id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_jira_group_mapping_department ON jira_group_mapping (department_id);

CREATE TABLE jira_category_mapping (
    jira_category_mapping_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    jira_id TEXT NOT NULL UNIQUE,
    jira_name TEXT NOT NULL,
    department_id BIGINT NOT NULL REFERENCES department (department_id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_jira_category_mapping_department ON jira_category_mapping (department_id);

--rollback DROP TABLE jira_category_mapping;
--rollback DROP TABLE jira_group_mapping;
--rollback DROP TABLE jira_role_mapping;
