--liquibase formatted sql

--changeset platform-console:C007-console-provisioning-attempt

-- One approval of a Sign-up and the steps it reached (AC-013.3). Kept forever. The id is the reference id of the logs.
CREATE TABLE provisioning_attempt (
    attempt_id          UUID PRIMARY KEY,
    workspace_signup_id UUID         NOT NULL REFERENCES workspace_signup,
    operator            VARCHAR(320) NOT NULL,
    started_at          TIMESTAMPTZ  NOT NULL,
    ended_at            TIMESTAMPTZ,
    result              VARCHAR(20)  NOT NULL,
    reason_code         VARCHAR(40),
    cleanup_needed      BOOLEAN      NOT NULL,
    refused_field       VARCHAR(40),
    refused_code        VARCHAR(40),
    refused_rule        VARCHAR(500),
    CONSTRAINT ck_provisioning_attempt_result CHECK (result IN ('RUNNING', 'SUCCEEDED', 'FAILED'))
);
CREATE INDEX idx_provisioning_attempt_signup ON provisioning_attempt (workspace_signup_id, started_at DESC);

CREATE TABLE provisioning_attempt_step (
    attempt_id UUID        NOT NULL REFERENCES provisioning_attempt,
    step       SMALLINT    NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    ended_at   TIMESTAMPTZ,
    result     VARCHAR(20) NOT NULL,
    PRIMARY KEY (attempt_id, step),
    CONSTRAINT ck_provisioning_attempt_step_step CHECK (step BETWEEN 0 AND 7),
    CONSTRAINT ck_provisioning_attempt_step_result CHECK (result IN ('RUNNING', 'DONE', 'FAILED'))
);
