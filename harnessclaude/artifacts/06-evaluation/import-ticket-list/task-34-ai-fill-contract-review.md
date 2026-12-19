---
module: import-ticket-list
feature: ai-fill-contract
task: 34
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 34: Contract for AI fill

## Summary
Commit `6431f67a` (repo `default`), judged as the code stands at HEAD `5c24a6d5`, with `main` (`cc84f99e`) merged in.

The contract has both endpoints (202, 401, 403, 404, 409), `AiFillState`, `AiFinding` and the row and preview fields the spec's Interface Contracts name. The backend DTOs and the generated client match it. The mocks drive the screen tests. No critical issue. **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Paths, operation ids and status codes match `ImportController.java:148-165`. The kinds and sections of `AiFinding` match the `ai` enums the web app labels (`AiFillTags.tsx:12-34`). |
| Completeness | pass | Every field of AC-018.14 is in the contract. `aiFillEligibleCount` is an extra response field, see Assumptions. |
| Correctness | pass | `generate:api` leaves no diff; typecheck passes. One mock differs from the backend (issue 1). |
| Integration | pass | Additive change: the new fields are optional, so existing clients keep working. Clean after the merge with `main`. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace import-ticket-list STORY-018 STORY-019` → `24/24 acceptance criteria have a test`. The tests of this task's criteria were opened and read:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-018.14 (shape) | `ImportPreviewServiceImplTest.thePreviewHoldsItsAiFill`, `openingARowMarksItOpenedAndShowsItsFindings`: each field of the preview, the row summary and the row detail | PASS |
| AC-018.1, AC-018.2, AC-018.8 (status codes) | `ImportControllerTest:410,424`: 202 for start and stop, 409 with MSG06 | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. [Low] The fill-solution mock keeps the Drafting mark. Where: `frontend/src/features/ticket-import/mocks/handlers.ts:461`. The backend clears it (`ImportPreviewRow.fillSolution` → `clearAiMarks`). Scenario: in mock mode, start AI fill and apply a Solution to a Drafting row. The row shows "Drafting…" again, and `advanceAiFill` then overwrites the saved Solution. The real backend discards that draft (AC-018.7), so a screen test of this case would prove the wrong behaviour. Fix: set `aiFillStatus: null`.

## Assumptions made
- `aiFillEligibleCount` is not named in the spec. It only serves the button rule of AC-019.1 and the design documents it, so it is accepted. The spec's Interface Contracts should name it.
- The failing `HttpMetricsLabelIT` does not count against this task: it also fails on `origin/main` without these features (see the test report).

## Test Report
See `task-34-ai-fill-contract-test-report.md`. Frontend checks all exit 0 (2375/2375 tests). Backend `mvn verify` exits 1 on one test outside this module, `HttpMetricsLabelIT` (BUG-492, open); 4928/4928 unit tests and 1544/1545 integration tests pass.
