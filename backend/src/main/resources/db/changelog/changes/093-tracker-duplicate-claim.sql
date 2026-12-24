--liquibase formatted sql

--changeset tracker:093-tracker-duplicate-claim
-- Holds a Possible duplicate decision while its Jira call runs, so two people cannot decide it at once (BUG-582).
ALTER TABLE suggestion_result ADD COLUMN duplicate_claimed_until TIMESTAMPTZ;

--rollback ALTER TABLE suggestion_result DROP COLUMN duplicate_claimed_until;
