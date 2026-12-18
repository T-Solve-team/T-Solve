--liquibase formatted sql

--changeset workspace:081-workspace-working-hours
-- AC-016.11 (KAN-507): the Workspace's Working hours, one window for every working weekday. The defaults fill every
-- existing row with 08:00-17:00, Monday-Friday, Asia/Ho_Chi_Minh and keep an insert naming no column valid.
-- The design named this changeset 060; that number was taken, so it takes the next free one (081).
ALTER TABLE workspace ADD COLUMN work_start TIME NOT NULL DEFAULT '08:00';
ALTER TABLE workspace ADD COLUMN work_end TIME NOT NULL DEFAULT '17:00';
ALTER TABLE workspace ADD COLUMN work_weekdays VARCHAR(62) NOT NULL DEFAULT 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY';
ALTER TABLE workspace ADD COLUMN work_time_zone VARCHAR(64) NOT NULL DEFAULT 'Asia/Ho_Chi_Minh';
ALTER TABLE workspace ADD CONSTRAINT ck_workspace_work_window CHECK (work_start < work_end);
--rollback ALTER TABLE workspace DROP CONSTRAINT ck_workspace_work_window;
--rollback ALTER TABLE workspace DROP COLUMN work_time_zone;
--rollback ALTER TABLE workspace DROP COLUMN work_weekdays;
--rollback ALTER TABLE workspace DROP COLUMN work_end;
--rollback ALTER TABLE workspace DROP COLUMN work_start;
