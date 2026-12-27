--liquibase formatted sql

--changeset wiki:099-wiki-confluence-page-selection
--comment: KAN-699 STORY-009: the Knowledge Manager chooses the pages to synchronise; no choice yet, no synchronisation
ALTER TABLE wiki_confluence_link
    ADD COLUMN default_selected BOOLEAN,
    ADD COLUMN page_marks JSONB NOT NULL DEFAULT '{}';

-- AC-009.31: a Space that was already linked keeps every page.
UPDATE wiki_confluence_link SET default_selected = TRUE;

--rollback ALTER TABLE wiki_confluence_link DROP COLUMN page_marks, DROP COLUMN default_selected;
