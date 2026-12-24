# Session log: Task 24 wiki-confluence-schema

**Module:** wiki
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

## Session 2026-12-17

### Working on: wiki-confluence-schema (STORY-009, KAN-509)
- Changeset `089-wiki-confluence-source.sql` (with rollback): table `wiki_confluence_link` (unique `space_id`, unique `space_key`, `sync_state` default `IDLE`); `wiki_document` gains `source`, `source_page_id`, `source_url`, `source_modified_at`, `source_author`, `not_at_source`, `access_unmapped`; owner and file columns nullable; check `ck_wiki_document_source_fields` (an upload keeps owner and file; a Confluence row has a page id and URL); partial unique index (`space_id`, `source_page_id`).
- `WikiDocument`: new fields, `fromConfluence`, `updateFromConfluence`, `markNotAtSource`, `markAccessUnmapped`; `fileSize` is `Long`. New `WikiDocumentSource`, `WikiConfluenceLink`, `WikiConfluenceLinkRepository`.
- Decision: `space_key` unique over the whole table (one Workspace per database), enforcing the "another Space of the Workspace" rule of AC-009.3.
- Tests: `WikiConfluenceSchemaIT` 5/5; `WikiUploadIT` 8/8; `WikiDocumentTypeMigrationIT` 2/2.
- `mvn verify`: unit 5032/5032; IT 1616/1617. The one failure, `HttpMetricsLabelIT` (platform), passes 5/5 alone: flaky, logged as BUG-514.
- `sdd.ts trace wiki STORY-009`: 5/22 (the rest belong to Tasks 25 to 29).
- Commit: default@2aaf4e0.
- Deviations: none.

### Next up
Task 25 wiki-confluence-client
