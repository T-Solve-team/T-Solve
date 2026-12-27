--liquibase formatted sql

--changeset wiki:098-wiki-confluence-folders
--comment: KAN-698 STORY-009: the Confluence page tree as folders; a page gone from Confluence is deleted, not marked
ALTER TABLE folder
    ADD COLUMN source_content_id VARCHAR(64),
    ADD COLUMN access_unmapped BOOLEAN NOT NULL DEFAULT FALSE,
    ALTER COLUMN name TYPE VARCHAR(200),
    DROP CONSTRAINT folder_level_check,
    ADD CONSTRAINT ck_folder_level CHECK (level >= 1 AND (level <= 3 OR source_content_id IS NOT NULL));

CREATE UNIQUE INDEX ux_folder_source_content ON folder (space_id, source_content_id)
    WHERE source_content_id IS NOT NULL;

-- Confluence contents are told apart by their id: names cut to 200 characters, or swapped in one run, may be equal.
DROP INDEX uq_folder_parent_name;
CREATE UNIQUE INDEX uq_folder_parent_name
    ON folder (space_id, COALESCE(parent_id, '00000000-0000-0000-0000-000000000000'::uuid), LOWER(name))
    WHERE source_content_id IS NULL;
DROP INDEX uq_wiki_document_published_title;
CREATE UNIQUE INDEX uq_wiki_document_published_title
    ON wiki_document (space_id, COALESCE(folder_id, '00000000-0000-0000-0000-000000000000'::uuid), LOWER(title))
    WHERE status = 'PUBLISHED' AND source = 'UPLOAD';

-- AC-009.31: without the mark these would count as live pages, so they go with it.
DELETE FROM wiki_document WHERE not_at_source;
ALTER TABLE wiki_document DROP COLUMN not_at_source;

--rollback ALTER TABLE wiki_document ADD COLUMN not_at_source BOOLEAN NOT NULL DEFAULT FALSE;
--rollback DELETE FROM wiki_document WHERE source = 'CONFLUENCE';
--rollback DELETE FROM folder WHERE source_content_id IS NOT NULL;
--rollback DROP INDEX uq_wiki_document_published_title;
--rollback CREATE UNIQUE INDEX uq_wiki_document_published_title ON wiki_document (space_id, COALESCE(folder_id, '00000000-0000-0000-0000-000000000000'::uuid), LOWER(title)) WHERE status = 'PUBLISHED';
--rollback DROP INDEX uq_folder_parent_name;
--rollback CREATE UNIQUE INDEX uq_folder_parent_name ON folder (space_id, COALESCE(parent_id, '00000000-0000-0000-0000-000000000000'::uuid), LOWER(name));
--rollback DROP INDEX ux_folder_source_content;
--rollback ALTER TABLE folder DROP CONSTRAINT ck_folder_level, DROP COLUMN access_unmapped, DROP COLUMN source_content_id, ALTER COLUMN name TYPE VARCHAR(100), ADD CONSTRAINT folder_level_check CHECK (level BETWEEN 1 AND 3);
