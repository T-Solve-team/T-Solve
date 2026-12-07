--liquibase formatted sql

--changeset identity:066-identity-allow-many-project-managers
DROP INDEX uq_membership_one_manager;

-- Note: rolling this back needs at most one Project Manager membership per Project.
--rollback CREATE UNIQUE INDEX uq_membership_one_manager ON project_membership (project_id) WHERE role_in_project = 'PROJECT_MANAGER';
