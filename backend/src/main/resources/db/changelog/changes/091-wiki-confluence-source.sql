--liquibase formatted sql

--changeset wiki:091-wiki-confluence-source
--comment: KAN-509 STORY-009: a Space linked to one Confluence space; its pages are documents with no Owner or file
CREATE TABLE wiki_confluence_link (
    wiki_confluence_link_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    space_id BIGINT NOT NULL UNIQUE REFERENCES space (space_id),
    space_key VARCHAR(255) NOT NULL UNIQUE,
    account_email VARCHAR(255) NOT NULL,
    api_token_encrypted TEXT NOT NULL,
    linked_by UUID NOT NULL REFERENCES app_user (id),
    linked_at TIMESTAMPTZ NOT NULL,
    sync_state VARCHAR(20) NOT NULL DEFAULT 'IDLE' CHECK (sync_state IN ('IDLE', 'QUEUED', 'RUNNING')),
    sync_reserved_at TIMESTAMPTZ,
    last_sync_at TIMESTAMPTZ,
    last_sync_result VARCHAR(20) CHECK (last_sync_result IN ('SUCCEEDED', 'FAILED')),
    last_sync_error_code VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

ALTER TABLE wiki_document
    ADD COLUMN source VARCHAR(20) NOT NULL DEFAULT 'UPLOAD' CHECK (source IN ('UPLOAD', 'CONFLUENCE')),
    ADD COLUMN source_page_id VARCHAR(64),
    ADD COLUMN source_url VARCHAR(2048),
    ADD COLUMN source_modified_at TIMESTAMPTZ,
    ADD COLUMN source_author VARCHAR(255),
    ADD COLUMN not_at_source BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN access_unmapped BOOLEAN NOT NULL DEFAULT FALSE,
    ALTER COLUMN owner_id DROP NOT NULL,
    ALTER COLUMN file_key DROP NOT NULL,
    ALTER COLUMN file_name DROP NOT NULL,
    ALTER COLUMN file_size DROP NOT NULL,
    ALTER COLUMN content_type DROP NOT NULL,
    ADD CONSTRAINT ck_wiki_document_source_fields CHECK (
        (source = 'UPLOAD' AND owner_id IS NOT NULL AND file_key IS NOT NULL AND file_name IS NOT NULL
            AND file_size IS NOT NULL AND content_type IS NOT NULL AND source_page_id IS NULL)
        OR (source = 'CONFLUENCE' AND source_page_id IS NOT NULL AND source_url IS NOT NULL));

CREATE UNIQUE INDEX ux_wiki_document_source_page ON wiki_document (space_id, source_page_id)
    WHERE source_page_id IS NOT NULL;

--rollback DROP INDEX ux_wiki_document_source_page;
--rollback DELETE FROM wiki_document WHERE source = 'CONFLUENCE';
--rollback ALTER TABLE wiki_document DROP CONSTRAINT ck_wiki_document_source_fields, DROP COLUMN access_unmapped, DROP COLUMN not_at_source, DROP COLUMN source_author, DROP COLUMN source_modified_at, DROP COLUMN source_url, DROP COLUMN source_page_id, DROP COLUMN source, ALTER COLUMN owner_id SET NOT NULL, ALTER COLUMN file_key SET NOT NULL, ALTER COLUMN file_name SET NOT NULL, ALTER COLUMN file_size SET NOT NULL, ALTER COLUMN content_type SET NOT NULL;
--rollback DROP TABLE wiki_confluence_link;
