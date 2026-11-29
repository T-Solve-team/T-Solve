--liquibase formatted sql

--changeset wiki:058-wiki-index-error
--comment: KAN-479: why the last indexing run failed, shown to the reader; null unless index_status is FAILED
ALTER TABLE wiki_document ADD COLUMN index_error varchar(200);

--rollback ALTER TABLE wiki_document DROP COLUMN index_error;
