--liquibase formatted sql

--changeset platform-console:C004-console-signup-audit

-- A company's request for a Workspace (STORY-002, STORY-004). Open Sign-ups hold their site name and Google domain.
CREATE TABLE workspace_signup (
    workspace_signup_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version             INT          NOT NULL DEFAULT 0,
    status              VARCHAR(20)  NOT NULL,
    company_name        VARCHAR(200) NOT NULL,
    site_name           VARCHAR(63)  NOT NULL,
    google_domain       VARCHAR(253) NOT NULL,
    email               VARCHAR(320) NOT NULL,
    mx_not_google       BOOLEAN      NOT NULL,
    submitted_at        TIMESTAMPTZ  NOT NULL,
    acted_by            VARCHAR(320),
    acted_at            TIMESTAMPTZ,
    reject_reason       VARCHAR(500),
    failure_step        VARCHAR(100),
    workspace_id        UUID,
    CONSTRAINT ck_workspace_signup_status
        CHECK (status IN ('PENDING_APPROVAL', 'PROVISIONING', 'APPROVED', 'REJECTED', 'REPLACED'))
);
CREATE UNIQUE INDEX ux_workspace_signup_open_site ON workspace_signup (lower(site_name))
    WHERE status IN ('PENDING_APPROVAL', 'PROVISIONING');
CREATE UNIQUE INDEX ux_workspace_signup_open_domain ON workspace_signup (lower(google_domain))
    WHERE status IN ('PENDING_APPROVAL', 'PROVISIONING');
CREATE INDEX idx_workspace_signup_status ON workspace_signup (status, submitted_at);

-- One email-code attempt (STORY-001): hashes only, never the code or a token in clear.
CREATE TABLE signup_email_code (
    attempt_id              UUID PRIMARY KEY,
    email                   VARCHAR(320) NOT NULL,
    code_hash               VARCHAR(100) NOT NULL,
    link_token_hash         VARCHAR(100) NOT NULL,
    verification_token_hash VARCHAR(100),
    wrong_tries             INT          NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ  NOT NULL,
    expires_at              TIMESTAMPTZ  NOT NULL,
    state                   VARCHAR(20)  NOT NULL,
    verified_until          TIMESTAMPTZ,
    mx_not_google           BOOLEAN,
    CONSTRAINT ck_signup_email_code_state
        CHECK (state IN ('SENT', 'VERIFIED', 'CONSUMED', 'LOCKED', 'REPLACED', 'EXPIRED'))
);
CREATE INDEX idx_signup_email_code_email ON signup_email_code (lower(email), created_at);
CREATE UNIQUE INDEX ux_signup_email_code_link ON signup_email_code (link_token_hash);

-- Every Operator action (AC-010.1) and every ops-script action (AC-010.8). The actor is an Operator email or
-- `ops-script:<os user>`; a script action on a site the catalog does not know has no target.
CREATE TABLE operator_audit_entry (
    operator_audit_entry_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    at                      TIMESTAMPTZ  NOT NULL,
    actor                   VARCHAR(320) NOT NULL,
    action                  VARCHAR(40)  NOT NULL,
    target_type             VARCHAR(20),
    target_id               UUID,
    company_name            VARCHAR(200),
    site_name               VARCHAR(63),
    signup_email_masked     VARCHAR(320),
    reason_code             VARCHAR(40),
    note                    VARCHAR(500),
    share_reason            BOOLEAN,
    result                  VARCHAR(200) NOT NULL,
    detail                  VARCHAR(500),
    CONSTRAINT ck_operator_audit_entry_target_type CHECK (target_type IN ('SIGNUP', 'WORKSPACE')),
    CONSTRAINT ck_operator_audit_entry_target CHECK ((target_type IS NULL) = (target_id IS NULL))
);
CREATE INDEX idx_operator_audit_entry_at ON operator_audit_entry (at DESC, operator_audit_entry_id DESC);
CREATE INDEX idx_operator_audit_entry_target ON operator_audit_entry (target_id, at DESC);
CREATE INDEX idx_operator_audit_entry_actor ON operator_audit_entry (actor, at DESC);
COMMENT ON TABLE operator_audit_entry IS 'tsolve:append-only';

--changeset platform-console:C004-operator-audit-entry-append-only splitStatements:false
-- The Registry user owns the catalog, so a REVOKE alone would not hold for it: the trigger refuses every role
-- (AC-010.2, the pattern of changeset 018).
REVOKE UPDATE, DELETE, TRUNCATE ON operator_audit_entry FROM PUBLIC;
CREATE FUNCTION refuse_operator_audit_entry_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'operator_audit_entry is append-only';
END;
$$;
CREATE TRIGGER operator_audit_entry_no_update_delete
    BEFORE UPDATE OR DELETE ON operator_audit_entry
    FOR EACH ROW EXECUTE FUNCTION refuse_operator_audit_entry_mutation();
CREATE TRIGGER operator_audit_entry_no_truncate
    BEFORE TRUNCATE ON operator_audit_entry
    FOR EACH STATEMENT EXECUTE FUNCTION refuse_operator_audit_entry_mutation();
