--liquibase formatted sql

--changeset ticket:084-ticket-import-ai-fill
ALTER TABLE import_preview
    ADD COLUMN ai_fill_status     TEXT CHECK (ai_fill_status IN ('RUNNING', 'DONE', 'STOPPED')),
    ADD COLUMN ai_fill_done       INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN ai_fill_total      INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN ai_fill_run_id     UUID,
    ADD COLUMN ai_fill_updated_at TIMESTAMPTZ;
CREATE UNIQUE INDEX import_preview_ai_fill_run_id_idx ON import_preview (ai_fill_run_id);

ALTER TABLE import_preview_row
    ADD COLUMN ai_fill_status TEXT CHECK (ai_fill_status IN ('DRAFTING', 'FAILED')),
    ADD COLUMN ai_drafted     BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN opened         BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN ai_checked     BOOLEAN,
    ADD COLUMN ai_findings    JSONB   NOT NULL DEFAULT '[]';

--rollback ALTER TABLE import_preview_row DROP COLUMN ai_fill_status, DROP COLUMN ai_drafted, DROP COLUMN opened, DROP COLUMN ai_checked, DROP COLUMN ai_findings;
--rollback DROP INDEX import_preview_ai_fill_run_id_idx;
--rollback ALTER TABLE import_preview DROP COLUMN ai_fill_status, DROP COLUMN ai_fill_done, DROP COLUMN ai_fill_total, DROP COLUMN ai_fill_run_id, DROP COLUMN ai_fill_updated_at;
