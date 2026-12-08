--liquibase formatted sql

--changeset notification:070-create-notification
CREATE TABLE notification (
    notification_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    recipient_account_id UUID NOT NULL,
    type TEXT NOT NULL,
    target_type TEXT NOT NULL,
    target_id TEXT NOT NULL,
    target_title VARCHAR(255) NOT NULL,
    target_key TEXT,
    jira_issue_key TEXT,
    project_name TEXT,
    text VARCHAR(1000),
    event_key TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX uq_notification_event
    ON notification (recipient_account_id, type, target_id, event_key)
    WHERE event_key IS NOT NULL;

CREATE INDEX idx_notification_recipient_read_created
    ON notification (recipient_account_id, read_at, created_at);

-- The nightly retention delete filters on created_at alone.
CREATE INDEX idx_notification_created_at
    ON notification (created_at);

--rollback DROP TABLE notification;
