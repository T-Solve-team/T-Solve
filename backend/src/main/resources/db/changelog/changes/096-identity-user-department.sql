--liquibase formatted sql

--changeset identity:096-identity-user-department
-- KAN-676, identity ID21: an Account belongs to several Departments, all equal; the one it has now stays (AC-013.30).
-- app_user.department_id and department_conflict are no longer read or written. A later migration drops them, so the
-- release before this one still starts on the migrated database.
CREATE TABLE user_department (
    user_id UUID NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    department_id BIGINT NOT NULL REFERENCES department (department_id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, department_id)
);
CREATE INDEX idx_user_department_department ON user_department (department_id);

INSERT INTO user_department (user_id, department_id)
SELECT id, department_id FROM app_user WHERE department_id IS NOT NULL;

--rollback DROP TABLE user_department;
