---
module: knowledge-gap
feature: kg-adapter-wiki-links
task: 24
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 24: Adapter for Wiki page links (KAN-552)

## Summary
`vn.tsolve.integration.KnowledgeGapWikiLinksAdapter implements GapWikiLinks` delegates to wiki's `WikiDocumentTitles.viewableTitle`, as OD8-A requires. The dependency runs integration -> wiki and integration -> knowledge-gap; wiki does not import knowledge-gap, and knowledge-gap reaches wiki only through the port. With a real bean present, `GapPorts.wikiPage` calls the adapter instead of answering empty. The three ITs that supply their own stub `GapWikiLinks` now mark it `@Primary`, so `ObjectProvider.getIfAvailable()` still resolves to the stub and their behaviour is unchanged. No blocking findings.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | A viewable page returns its title (AC-005.1); an unviewable or unknown one returns empty, which the close service maps to 400 `MSG_NEW_KG_3` (AC-005.3, `KnowledgeGapCommandServiceImpl.java:167`). |
| Completeness | pass | Adapter, unit test and `GapPortsBootIT` (now expects the adapter bean) match the plan's Task 24 file list. |
| Correctness | pass | Adapter, GapPorts, close and reopen tests pass; `spotless:check` pass. |
| Integration | pass | No module cycle. The adapter now hits the database, so the two `ports.wikiPage` assertions in `GapPortsBootIT` run inside `scope.runIn(ACME, ...)`. |

## Stage 1: Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-005.1 `WIKI_PAGE` close uses `GapWikiLinks.wikiPage` | PASS | `KnowledgeGapWikiLinksAdapterTest.returnsTitleOfAViewableWikiPage_AC_005_1`; `GapPortsBootIT` (adapter is the single `GapWikiLinks` bean); `KnowledgeGapCloseIT` |
| 2 | AC-005.3 page the caller cannot open -> empty -> 400 `MSG_NEW_KG_3` | PASS | `KnowledgeGapWikiLinksAdapterTest.answersEmptyForAPageTheAccountCannotView_AC_005_3`; `GapPortsBootIT` unknown page empty |

No end-to-end test closes a gap with a real wiki page. Acceptable: each hop is tested (wiki IT, adapter unit test, close IT with a stub) and the adapter is a one-line delegate.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-005`: `AC-005.1` and `AC-005.3` covered (GapPortsTest, KnowledgeGapCloseTest, KnowledgeGapControllerTest, KnowledgeGapWikiLinksAdapterTest, GapPortsBootIT, KnowledgeGapCloseIT).

## Other scope items checked
- **BUG-458 row (`docs/bug-log.md`)**: correct. On `main` (#556, 99e295df) `IssueCreatedServiceImpl.record` stores the row with `payload.hasLabel(ASKED_LABEL)` as `askedBefore` and enqueues the job (lines 89-100); the old skip is gone. The tests the row names exist: `IssueCreatedServiceImplTest.storesAnIssueCreatedFromAskTsolveWithTheFlagAndEnqueuesOneJob_AC_011_8` (row saved with the flag, one job) and `IssueAssistRoutingTest.neverPostsForAnIssueAskedFirstEvenWhenStoredSimple_AC_011_8` (hand-over, no Automatic comment). The row's reference to Task 39 / #556 is consistent.
- **Plan edits**: wiki Task 23 and knowledge-gap Task 24 agree on names (`WikiDocumentTitles.viewableTitle`, features `wiki-viewable-title` / `kg-adapter-wiki-links`, dependency each way); the file lists match the diff. `progress.json` adds `wiki-viewable-title: pending`.

## Issues
None blocking. Informational:
1. `progress.json` — `wiki-viewable-title` and `kg-adapter-wiki-links` are still `pending`; proposed status after this review is `passing` for both (the card did not ask me to change it).
2. `GapReopenIT`, `KnowledgeGapCloseIT` — the `@Primary` stubs hide the real adapter there by design; only `GapPortsBootIT` loads it.

## Test Report
From `backend/`, offline: `mvn verify` restricted to `KnowledgeGapWikiLinksAdapterTest, GapPortsTest, KnowledgeGapCloseTest, WikiDocumentTitlesImplTest` and ITs `GapPortsBootIT, GapReopenIT, KnowledgeGapCloseIT, WikiDocumentTitlesIT, WikiAccessIT`. Surefire 29 run, 0 failed; failsafe 44 run, 0 failed (`GapReopenIT` 5, `KnowledgeGapCloseIT` 3, `GapPortsBootIT` nested 1 + 3); `spotless:check` pass; BUILD SUCCESS. The developer's 336-test run (wiki + knowledge-gap) was not repeated.
