--liquibase formatted sql

--changeset project:082-project-issue-assist-settings
ALTER TABLE project
    ALTER COLUMN department_id DROP NOT NULL,
    ADD COLUMN assist_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN confidence_threshold NUMERIC(3,2),
    ADD COLUMN auto_close_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN auto_close_reminder_hours INTEGER NOT NULL DEFAULT 8,
    ADD COLUMN auto_close_close_hours INTEGER NOT NULL DEFAULT 16,
    ADD COLUMN default_resolver_id UUID REFERENCES app_user (id),
    ADD COLUMN needs_update_helpful_rate NUMERIC(3,2),
    ADD COLUMN needs_update_min_ratings INTEGER,
    ADD COLUMN needs_update_wrong_marks INTEGER,
    ADD COLUMN needs_update_wrong_days INTEGER,
    ADD CONSTRAINT ck_project_confidence_threshold CHECK (
        confidence_threshold IN (0.50, 0.55, 0.60, 0.65, 0.70, 0.75, 0.80, 0.85, 0.90, 0.95)
    ),
    ADD CONSTRAINT ck_project_auto_close_hours CHECK (
        auto_close_reminder_hours >= 2
        AND auto_close_close_hours >= 1
        AND auto_close_reminder_hours + auto_close_close_hours <= 40
    ),
    ADD CONSTRAINT ck_project_needs_update_helpful_rate CHECK (
        needs_update_helpful_rate BETWEEN 0.00 AND 1.00
    ),
    ADD CONSTRAINT ck_project_needs_update_min_ratings CHECK (
        needs_update_min_ratings BETWEEN 1 AND 100
    ),
    ADD CONSTRAINT ck_project_needs_update_wrong_marks CHECK (
        needs_update_wrong_marks BETWEEN 1 AND 100
    ),
    ADD CONSTRAINT ck_project_needs_update_wrong_days CHECK (
        needs_update_wrong_days BETWEEN 1 AND 365
    );

--rollback ALTER TABLE project DROP CONSTRAINT ck_project_needs_update_wrong_days;
--rollback ALTER TABLE project DROP CONSTRAINT ck_project_needs_update_wrong_marks;
--rollback ALTER TABLE project DROP CONSTRAINT ck_project_needs_update_min_ratings;
--rollback ALTER TABLE project DROP CONSTRAINT ck_project_needs_update_helpful_rate;
--rollback ALTER TABLE project DROP CONSTRAINT ck_project_auto_close_hours;
--rollback ALTER TABLE project DROP CONSTRAINT ck_project_confidence_threshold;
--rollback ALTER TABLE project DROP COLUMN needs_update_wrong_days, DROP COLUMN needs_update_wrong_marks, DROP COLUMN needs_update_min_ratings, DROP COLUMN needs_update_helpful_rate, DROP COLUMN default_resolver_id, DROP COLUMN auto_close_close_hours, DROP COLUMN auto_close_reminder_hours, DROP COLUMN auto_close_enabled, DROP COLUMN confidence_threshold, DROP COLUMN assist_enabled;
--rollback ALTER TABLE project ALTER COLUMN department_id SET NOT NULL;
