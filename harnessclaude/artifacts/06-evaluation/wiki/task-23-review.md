---
module: wiki
feature: wiki-viewable-title
task: 23
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: wiki — Task 23: Title of a viewable Wiki document for knowledge gaps (KAN-552)

## Summary
`WikiDocumentTitles.viewableTitle(accountId, documentId)` answers the title through `AccessRepository.findViewableTitle`, which uses the same `FROM wiki_document w JOIN space s ... WHERE ... AND AccessSql.VIEWABLE_DOCUMENT` shape as `findAvailableDocuments` (`AccessRepository.java:44-53`). The two therefore agree by construction, and the IT asserts the agreement case by case against `WikiDocumentAccessImpl.available`. Wiki imports nothing from knowledge-gap (no `knowledgegap` import under `backend/src/main/java/vn/tsolve/wiki`). Read only, no logging, null arguments answer empty without a query. No blocking findings.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Published + Active Space/Department + Active viewer + Company-wide or viewable Space comes from the shared predicate; unknown, purged, Trashed, hidden Space, deleted Department and deactivated viewer all answer empty (IT). |
| Completeness | pass | AC-001.13 and AC-001.8 covered. AC-009.9 / AC-009.11 are not testable yet (no `not_at_source` / `accessUnmapped` column); they are inherited through `VIEWABLE_DOCUMENT` when STORY-009 lands, and `assertViewable` / `assertNotViewable` compare against `WikiDocumentAccess.available`, so a later change to the predicate stays in step. |
| Correctness | pass | Task 23 tests: 0 failures; `spotless:check` pass. |
| Integration | pass | `WikiDocumentTitles` lives in `vn.tsolve.wiki.service` with no knowledge-gap import; the only consumer is the adapter in `vn.tsolve.integration` (Task 24). Spec names the port as knowledge-gap's `GapWikiLinks` (spec.md:368); met through the adapter per OD8-A. |

## Stage 1: Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-001.13 title when viewable under AC-001.8's rule, else empty | PASS | `WikiDocumentTitlesIT` (3 tests), `WikiDocumentTitlesImplTest` (2 tests) |
| 2 | AC-001.8 unchanged (`available` still the same query) | PASS | `WikiAccessIT` 29 tests pass |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace wiki STORY-001`, run in this worktree: `AC-001.13` covered by `WikiDocumentTitlesImplTest.java` and `WikiDocumentTitlesIT.java`; `AC-001.8` covered by `WikiPortsTest.java` and `WikiAccessIT.java`. (Run in the main checkout, AC-001.13 shows uncovered only because the tests are on this branch.)

## Issues
None blocking. Informational:
1. `WikiDocumentTitlesIT.java` — no test for a `DRAFT` document, though the plan lists Draft among the empty cases. The shared predicate (`w.status = 'PUBLISHED'`) covers it and the Trashed case exercises the same clause. Fix: add one Draft row to the not-viewable test when convenient.
2. `AccessRepository.java:53` — `Optional<String>` over a native query relies on `wiki_document_id` being unique (primary key, so it holds).

## Security
Authorisation read: the viewer id comes from the caller, the predicate requires an Active viewer, the answer is a title only. Parameters are bound. No ids or titles logged. No finding.

## Test Report
From `backend/`, offline: `mvn verify -Dtest=WikiDocumentTitlesImplTest,KnowledgeGapWikiLinksAdapterTest,GapPortsTest,KnowledgeGapCloseTest -Dit.test=WikiDocumentTitlesIT,GapPortsBootIT,GapReopenIT,KnowledgeGapCloseIT,WikiAccessIT`. Surefire 29 run, 0 failed; failsafe 44 run, 0 failed (`WikiDocumentTitlesIT` 3, `WikiAccessIT` 29); `spotless:check` pass; BUILD SUCCESS. The developer's 336-test run (wiki + knowledge-gap) was not repeated.
