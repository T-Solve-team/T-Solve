---
module: wiki
feature: wiki-confluence-link-api
task: 26
verdict: pass
attempt: 1
date: 2026-12-19
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: wiki — Task 26: Link, unlink and replace the credential

## Summary
Reviewed `default@6cc18d2c..035ab076` against STORY-009. The task owns AC-009.2, -.3, -.4, -.13, -.15, -.16 (`LINK`, `UNLINK`, `CREDENTIAL`), -.17 and -.22. Final code read at `9429280d`, because Task 27 also changed `WikiConfluenceServiceImpl`.

The three endpoints behave as the spec says. Validation answers MSG01 and MSG02. Confluence is checked with `readSpace` before any transaction opens. Link answers 502 MSG50 on failure and 409 MSG06 when the Space is not empty or is already linked; the space-row lock and the `UNIQUE` constraints guard a concurrent link. The token is stored only through `TokenCipher.encrypt`. It is never returned (`WikiConfluenceLink` has no token field), never audited (details hold only `operation`, `source` and `spaceKey`), and never logged: both request DTOs override `toString` to leave it out, and warnings log only exception class names. Authorisation answers 404 MSG04 for an unknown or inactive Space, then 403 MSG08 for a non-manager, before anything changes. Unlink deletes the documents and the link in one transaction, and passages go by `ON DELETE CASCADE`. The first sync is queued after commit.

No CRITICAL finding. Informational issues are below. Issue 1 is the cause of the CRITICAL finding in the Task 27 review.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Link, re-credential, unlink and settings `confluence` match AC-009.2/.3/.4/.13/.15/.17/.22 |
| Completeness | pass | Every owned AC has a named test (trace below) |
| Correctness | pass | Test run delegated to the main session's full `mvn verify` (see Test Report). Unit tests are mock-based; see issue 3 |
| Integration | pass | `WikiSpaceSettings.confluence` and OpenAPI contract present; generated client committed |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace wiki STORY-009`: 21/22 criteria have a test. Task 26's ACs are all covered:
- AC-009.2: WikiConfluenceControllerTest, WikiConfluenceServiceImplTest
- AC-009.3: WikiConfluenceControllerTest, ConfluenceClientTest, WikiConfluenceServiceImplTest, WikiConfluenceSchemaIT
- AC-009.4: WikiConfluenceServiceImplTest
- AC-009.13: WikiConfluenceControllerTest, WikiConfluenceLinkIT, WikiConfluenceSyncIT
- AC-009.15: WikiConfluenceControllerTest, WikiConfluenceServiceImplTest, WikiConfluenceSyncIT
- AC-009.16: WikiConfluenceServiceImplTest, WikiConfluenceSyncIT
- AC-009.17: WikiConfluenceControllerTest, WikiConfluenceServiceImplTest
- AC-009.22: WikiConfluenceControllerTest, WikiConfluenceServiceImplTest
- (AC-009.21 is missing a test, but this task does not own it. Task 29 or the audit-log work does.)

## Issues
Informational (does not block):
1. `backend/src/main/java/vn/tsolve/wiki/service/impl/WikiConfluenceServiceImpl.java:133-138`: unlink locks the Space row, but not the link row, before `deleteDocumentsOfSpace`. A sync write phase can hold the link row and insert pages while unlink runs. Its pages are not in the DELETE's snapshot, so they survive the unlink. The CRITICAL finding is filed against Task 27, which owns "a running sync stores nothing". Fix: take `links.lockById(link.getId())` (`FOR UPDATE`) before deleting the documents.
2. `WikiConfluenceServiceImpl.java:122-126` with `entity/SpaceConfluenceLink.java` (no `@DynamicUpdate`): `replaceCredential` loads the link without a lock. Hibernate then writes every column. A sync that started or finished in between has its `sync_state` and `last_sync_*` overwritten with stale values. That can bring back `RUNNING` (Sync now does nothing until the 2 × interval takeover), or reset to `IDLE` and allow a second concurrent run. Fix: `lockById`, or a native UPDATE of `account_email`, `api_token_encrypted` and `updated_at` only.
3. `backend/src/main/java/vn/tsolve/wiki/repository/SpaceConfluenceLinkRepository.java:27-36`: the native `spaceHoldsContent` and `deleteDocumentsOfSpace`, and the unlink transaction, are tested only with mocked repositories. No IT runs link or unlink against PostgreSQL. `WikiConfluenceLinkIT` covers only the settings projection. Fix: add an IT for link refused on a non-empty Space, and for unlink deleting the documents and passages.
4. `SpaceConfluenceLinkRepository.java:19` and `089-wiki-confluence-source.sql` `space_key UNIQUE`: the duplicate check is case-sensitive. `sup` and `SUP` could be linked to two Spaces. Fix: normalise the key (upper case) or compare with `lower()`.

## Assumptions made
- Issue 1 is filed as CRITICAL against Task 27 only, not here. AC-009.15's "a running sync stores nothing" clause is Task 27's scope, and the race needs the sync handler. Judgment call for the user: should Task 26 also fail?
- Issue 2 is rated informational. The window is milliseconds (Confluence is called before the transaction opens) and the state heals itself after 2 × interval. Judgment call: whether a possible second concurrent run (AC-009.5, "at most one run") should block.
- 404 is answered before 403 (an unknown Space gives 404 even to a non-manager). This was taken as the intended order.

## Test Report
See task-26-wiki-confluence-link-api-test-report.md (main session full run)
