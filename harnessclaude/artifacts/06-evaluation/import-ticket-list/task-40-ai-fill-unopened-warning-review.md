---
module: import-ticket-list
feature: ai-fill-unopened-warning
task: 40
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 40: Warn before publishing unopened AI drafts

## Summary
Commit `bdca6a7b` (repo `default`), judged as the code stands at HEAD `5c24a6d5`, with `main` (`cc84f99e`) merged in.

Confirm and Finish ask `MSG_NEW_IMPORT_1` with the number of AI drafts not opened. Cancel sends nothing; OK sends one Confirm. The message text matches the spec. No critical issue. **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `ImportPreviewPage.tsx:249` asks when the count is above 0, and the dialog at `:288-297` sends only on OK. |
| Completeness | pass | AC-019.7 has tests for Finish, Confirm, refusal, and no question at 0. |
| Correctness | pass | OK goes through the existing double-click guard, so one request is sent. |
| Integration | pass | One page serves both previews, so Confirm and Finish share the code. The catalog holds the key next to the keys `main` added. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace import-ticket-list STORY-018 STORY-019` → `24/24 acceptance criteria have a test`. The tests of this task's criteria were opened and read:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-019.7 | `AiFillTags.test.tsx:182`: Finish asks with 3, Cancel sends 0 requests and keeps the rows, OK sends 1 | PASS |
| AC-019.7 | `AiFillTags.test.tsx:204`: Confirm of a file without Solutions asks the same | PASS |
| AC-019.7 | `AiFillTags.test.tsx:222`: no question once every draft was opened | PASS |
| AC-019.7 | `catalog.test.ts:193`: the text and the confirm type | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. [Info] Shared files changed: `frontend/src/shared/messages/catalog.ts` and its test. `frontend/AGENTS.md` rule 10 asks for the FE Lead's review in the pull request.

## Assumptions made
- The warning is on the web screen only. The backend does not refuse a Confirm with unopened drafts, because the spec's Out of Scope says warnings only (A7, A9).
- Apply & publish of one row does not ask: the Project Manager has that row open.
- The failing `HttpMetricsLabelIT` does not count against this task: it also fails on `origin/main` without these features (see the test report).

## Test Report
See `task-40-ai-fill-unopened-warning-test-report.md`. Frontend checks all exit 0 (2375/2375 tests). Backend `mvn verify` exits 1 on one test outside this module, `HttpMetricsLabelIT` (BUG-492, open); 4928/4928 unit tests and 1544/1545 integration tests pass.
