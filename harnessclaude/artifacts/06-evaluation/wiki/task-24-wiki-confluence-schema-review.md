---
module: wiki
feature: wiki-confluence-schema
task: 24
verdict: pass
attempt: 1
date: 2026-12-19
reviewer: harnessclaude-reviewer
---

# Review: wiki — Task 24: Confluence link schema

## Summary
Range `default: d5261f24..2aaf4e00` (commit 2aaf4e00). Changeset `089-wiki-confluence-source.sql` adds `wiki_confluence_link` and the Confluence columns on `wiki_document`, and it has a rollback. The changeset also relaxes the owner and file columns, guards them with a source check, and adds a partial unique index on (`space_id`, `source_page_id`). The commit also adds the `WikiConfluenceLink` entity and repository, the `WikiDocumentSource` enum, and the `WikiDocument.fromConfluence` / `updateFromConfluence` / mark methods. The schema matches the spec's Interface Contracts (link table fields, `wiki_document` columns, existing rows `UPLOAD`) and the parts of AC-009.1, AC-009.7, AC-009.8 and AC-009.13 that live in the schema. No CRITICAL finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | The token column is `api_token_encrypted TEXT`, and the entity takes only an already-encrypted string. Encrypting with `TokenCipher` is Task 26's job. `fromConfluence` sets top level, `DEPARTMENT`, `OTHER`, `PUBLISHED`, no Owner and no file (AC-009.7). The unique index stops a second document for one page id in a Space (AC-009.8). The link holds the key, email, linked by/at and the last sync time, result and error code (AC-009.13). One link per Space and one Space per Confluence key (AC-009.3). |
| Completeness | pass | Every column the spec's "Database" line lists is present. The extra `sync_state` / `sync_reserved_at` columns support AC-009.6 (at most one queued or running sync). |
| Correctness | pass | `WikiConfluenceSchemaIT` checks: existing rows read as `UPLOAD` with both flags false; a Confluence row with no owner or file is accepted; an upload row with no file is refused; a duplicate page id in one Space is refused but allowed in another Space; duplicate links are refused. The main session runs `mvn verify`; this review did not run Maven (see Assumptions). |
| Integration | pass | Changing `getFileSize()` from `long` to `Long` leaves its only caller (`WikiUploadServiceImpl:230`) working, because upload rows always have a size under the check constraint. The changeset is in the master changelog before the tenant-guard changeset, so the new table gets the `tenant_guard` policy. Each Workspace has its own database, so the global UNIQUE on `space_key` is per Workspace, as AC-009.3 needs. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace wiki STORY-009` → 21/22. The criteria this task owns are all covered:
- AC-009.1 ✓ (ConfluenceClientTest, WikiConfluenceServiceImplTest)
- AC-009.7 ✓ (WikiConfluenceSchemaIT, ConfluenceStorageTextTest, ConfluenceClientTest, WikiConfluenceSyncIT)
- AC-009.8 ✓ (WikiConfluenceSchemaIT, WikiConfluenceSyncIT)
- AC-009.13 ✓ (WikiConfluenceControllerTest, WikiConfluenceLinkIT, WikiConfluenceSyncIT)

The only gap is AC-009.21 ✗ (Audit Log label), which this task does not own. It is tested under `frontend/src/features/audit-log` (KAN-499), outside the module's trace paths.

## Issues
None blocking. Informational:
1. INFO — `backend/src/main/resources/db/changelog/changes/089-wiki-confluence-source.sql:9`: the `space_key` UNIQUE is case-sensitive, so `sup` and `SUP` could be linked to two Spaces. Suggested fix: normalise the key when it is stored (Task 26) or use a `lower(space_key)` unique index.
2. INFO — `backend/src/test/java/vn/tsolve/wiki/WikiConfluenceSchemaIT.java:12`: the "existing rows" test inserts its row after the migration, so it proves the column DEFAULT, not a backfill. This is acceptable because PostgreSQL fills existing rows with the DEFAULT on `ADD COLUMN … NOT NULL DEFAULT`. The test is named for AC-009.18, while the task listed AC-009.7/.8/.13.
3. INFO — `WikiConfluenceSchemaIT` has no test named AC-009.1 or AC-009.13. Those criteria are covered by tests from Tasks 25 and 26, which is why trace shows them.

## Assumptions made
- The dispatcher said not to run Maven, to avoid colliding with the main session's `mvn verify`. Test results therefore come from the main session's full run, not from a run by this reviewer.
- I counted the AC-009.1/.13 coverage from later tasks' tests (Tasks 25 and 26 on the same branch) as enough for this schema task, since the behaviour (encryption, the answer shape) is implemented there.

## Test Report
See task-24-wiki-confluence-schema-test-report.md (main session full run)
