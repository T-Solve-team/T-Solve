--liquibase formatted sql

--changeset tracker:090-tracker-auto-assigned-event
-- STORY-023, AC-023.3: the timeline event of an Issue the tracker auto-assigned.
ALTER TABLE issue_assist_event DROP CONSTRAINT ck_issue_assist_event_type;
ALTER TABLE issue_assist_event ADD CONSTRAINT ck_issue_assist_event_type CHECK (event_type IN (
    'COMMENTED', 'ANSWERED', 'CLOSED', 'CLOSED_NO_RESPONSE',
    'REMINDED', 'HANDED_OVER', 'REASSIGNED', 'COUNTDOWN_STOPPED',
    'DUPLICATE_LINKED', 'DUPLICATE_DISMISSED', 'ACTION_FAILED', 'REOPENED',
    'AUTO_ASSIGNED'
));
--rollback ALTER TABLE issue_assist_event DROP CONSTRAINT ck_issue_assist_event_type;
--rollback ALTER TABLE issue_assist_event ADD CONSTRAINT ck_issue_assist_event_type CHECK (event_type IN ('COMMENTED', 'ANSWERED', 'CLOSED', 'CLOSED_NO_RESPONSE', 'REMINDED', 'HANDED_OVER', 'REASSIGNED', 'COUNTDOWN_STOPPED', 'DUPLICATE_LINKED', 'DUPLICATE_DISMISSED', 'ACTION_FAILED', 'REOPENED'));
