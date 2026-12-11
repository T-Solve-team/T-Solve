--liquibase formatted sql

--changeset tracker:075-tracker-issue-assist
-- KAN-544 (STORY-021, STORY-020, STORY-018, OD10 option b): Issue Assist outcome, timeline, countdown and
-- classification/duplicate storage on suggestion_result, plus issue_assist_event and tracker_countdown_pause.

ALTER TABLE suggestion_result
    ADD COLUMN outcome                 VARCHAR(30),
    ADD COLUMN resolver_id             UUID REFERENCES app_user (id) ON DELETE SET NULL,
    ADD COLUMN duplicate_decision      VARCHAR(10),
    ADD COLUMN countdown_state         VARCHAR(20),
    ADD COLUMN countdown_from          TIMESTAMPTZ,
    ADD COLUMN countdown_due_at        TIMESTAMPTZ,
    ADD COLUMN countdown_attempts      INT NOT NULL DEFAULT 0,
    ADD COLUMN countdown_claimed_until TIMESTAMPTZ,
    ADD COLUMN reminded_at             TIMESTAMPTZ,
    ADD COLUMN reminder_comment_id     VARCHAR(50),
    ADD COLUMN closed_at               TIMESTAMPTZ,
    ADD COLUMN confidence              NUMERIC(4,3),
    ADD COLUMN classification          VARCHAR(10),
    ADD COLUMN complex_reason          VARCHAR(20),
    ADD COLUMN duplicate_issue_key     VARCHAR(50),
    ADD COLUMN duplicate_similarity    NUMERIC(4,3),
    ADD COLUMN best_ticket_id          UUID,
    ADD CONSTRAINT ck_suggestion_outcome CHECK (outcome IN (
        'WAITING_FOR_REPORTER', 'SOLVED_AUTOMATICALLY', 'CLOSED_NO_RESPONSE',
        'HANDED_TO_PERSON', 'REOPENED', 'NO_SUGGESTION'
    )),
    ADD CONSTRAINT ck_suggestion_duplicate_decision CHECK (duplicate_decision IN ('CONFIRMED', 'DISMISSED')),
    ADD CONSTRAINT ck_suggestion_countdown_state CHECK (countdown_state IN (
        'PENDING', 'REMINDER_DUE', 'CLOSE_DUE', 'STOPPED', 'FINISHED'
    ));

CREATE INDEX idx_suggestion_countdown_due
    ON suggestion_result (countdown_state, countdown_due_at)
    WHERE countdown_state IN ('PENDING', 'REMINDER_DUE', 'CLOSE_DUE');

CREATE TABLE issue_assist_event (
    issue_assist_event_id UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    suggestion_id         UUID        NOT NULL REFERENCES suggestion_result (suggestion_id) ON DELETE CASCADE,
    event_type            VARCHAR(30) NOT NULL,
    occurred_at           TIMESTAMPTZ NOT NULL,
    actor_type            VARCHAR(10) NOT NULL,
    actor_account_id      UUID,
    resolver_id           UUID,
    previous_resolver_id  UUID,
    reason                VARCHAR(40),
    text                  VARCHAR(500),
    dedupe_key            VARCHAR(100),
    CONSTRAINT ck_issue_assist_event_type CHECK (event_type IN (
        'COMMENTED', 'ANSWERED', 'CLOSED', 'CLOSED_NO_RESPONSE',
        'REMINDED', 'HANDED_OVER', 'REASSIGNED', 'COUNTDOWN_STOPPED',
        'DUPLICATE_LINKED', 'DUPLICATE_DISMISSED', 'ACTION_FAILED', 'REOPENED'
    )),
    CONSTRAINT ck_issue_assist_event_actor CHECK (actor_type IN ('SYSTEM', 'ACCOUNT', 'REPORTER')),
    CONSTRAINT ck_issue_assist_event_text CHECK (text IS NULL OR event_type = 'ANSWERED')
);

COMMENT ON TABLE issue_assist_event IS 'tsolve:append-only';

CREATE INDEX idx_issue_assist_event_timeline
    ON issue_assist_event (suggestion_id, occurred_at, issue_assist_event_id);

CREATE UNIQUE INDEX uq_issue_assist_event_dedupe
    ON issue_assist_event (suggestion_id, dedupe_key)
    WHERE dedupe_key IS NOT NULL;

CREATE TABLE tracker_countdown_pause (
    tracker_countdown_pause_id UUID    PRIMARY KEY DEFAULT gen_random_uuid(),
    singleton                  BOOLEAN NOT NULL DEFAULT TRUE UNIQUE CHECK (singleton),
    suspended_at               TIMESTAMPTZ,
    jira_lost_at               TIMESTAMPTZ,
    paused_since               TIMESTAMPTZ
);

--rollback DROP TABLE tracker_countdown_pause;
--rollback DROP TABLE issue_assist_event;
--rollback DROP INDEX idx_suggestion_countdown_due;
--rollback ALTER TABLE suggestion_result DROP CONSTRAINT ck_suggestion_countdown_state;
--rollback ALTER TABLE suggestion_result DROP CONSTRAINT ck_suggestion_duplicate_decision;
--rollback ALTER TABLE suggestion_result DROP CONSTRAINT ck_suggestion_outcome;
--rollback ALTER TABLE suggestion_result DROP COLUMN best_ticket_id, DROP COLUMN duplicate_similarity, DROP COLUMN duplicate_issue_key, DROP COLUMN complex_reason, DROP COLUMN classification, DROP COLUMN confidence, DROP COLUMN closed_at, DROP COLUMN reminder_comment_id, DROP COLUMN reminded_at, DROP COLUMN countdown_claimed_until, DROP COLUMN countdown_attempts, DROP COLUMN countdown_due_at, DROP COLUMN countdown_from, DROP COLUMN countdown_state, DROP COLUMN duplicate_decision, DROP COLUMN resolver_id, DROP COLUMN outcome;
