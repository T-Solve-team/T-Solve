---
module: search
feature: give-feedback-connect
task: 17
verdict: pass
attempt: 2
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 1
currentIteration: 2
---

# Review: search — Task 17: Connect Give Feedback to the backend (STORY-003, STORY-008)

## Summary
Task 17 changes no frontend feature file by design: the `giveFeedback` operation and `TicketFeedbackRequest` already
match the backend. I judged the current code on `chore/KAN-503-search-evaluate` (main at `03ec8469`) against the
current spec. Squash `b517aa44` (#132) holds the backend Feedback API that Task 17 connects to. The popup is in
`frontend/src/features/feedback/`. Every AC-003.1 to AC-003.11 and AC-004.4 has a test that names it, and the
STORY-008 backend criteria have tests too. I ran the three feedback test files: 25 of 25 pass. No CRITICAL or High
finding. Verdict: pass. An earlier review of Task 17 exists inside `task-16-17-ticket-feedback-review.md` (pass,
2026-11-06, attempt 1), so this is attempt 2.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `GiveFeedbackModal.tsx:60-79`: submit sends `{isHelpful, comment: trimmed or null}` (AC-003.5); a ref blocks a second send (AC-003.7, `:57-63`); `onSuccess: onClose` and `useSendFeedback.ts:9` shows MSG26 (AC-003.6); `onError` (`:71-75`) leaves 401 to the global handler, puts field errors under their fields through `applyApiErrors` (AC-003.8) and otherwise calls `showMessage(error.code, error.params)` with the popup open (AC-003.9). The required rule (`type: 'boolean'`) gives MSG01 (AC-003.3) and `rules.maxLength` gives MSG02 (AC-003.4). `FormModal` gives Cancel and the close icon (AC-003.10). |
| Completeness | pass | `trace` shows 18 of 18 criteria with a test. `GiveFeedbackModal` and its props `ticketId`, `isOpen`, `onClose` are exported by `features/feedback/index.ts` (AC-003.11). MSW handler `mocks/handlers.ts` keeps AC-004.4: 204, 400 MSG01 on `isHelpful`, 400 MSG02 on `comment`, 404 for an unknown ticket. |
| Correctness | pass | Focused run: 3 files, 25 tests pass (see test report). One cold first run timed out one test at 30 s on a loaded machine; the rerun passed. The backend Feedback tests are CI evidence only (Docker not available). |
| Integration | pass | Hook `useGiveFeedback` is the generated client for `PUT /api/v1/tickets/{ticketId}/feedback` (`frontend/openapi/tsolve-api.yaml:3783-3803`: 204/400/401/403/404, body `TicketFeedbackRequest`). A 404 from the backend carries MSG04, so the popup shows it and stays open (AC-003.9). A 400 carries `fieldErrors[{field, code}]` with the `isHelpful` and `comment` names the popup reads (AC-003.8). |

## Traceability
```
  ✓ AC-003.1 .. AC-003.11  frontend/src/features/feedback/components/GiveFeedbackModal.test.tsx
  ✓ AC-003.12, AC-003.13   frontend/src/features/feedback/components/GiveFeedbackButton.test.tsx
  ✓ AC-008.1  TicketFeedbackServiceImplTest, TicketFeedbackControllerTest
  ✓ AC-008.2  TicketFeedbackRepositoryIT
  ✓ AC-008.3  TicketFeedbackServiceImplTest, TicketFeedbackControllerTest, TicketFeedbackRepositoryIT
  ✓ AC-008.4  TicketFeedbackControllerTest
  ✓ AC-008.5  TicketFeedbackControllerTest
trace search (STORY-003, STORY-008): 18/18 acceptance criteria have a test
```
AC-004.4 is covered by `mocks/handlers.test.ts` (four tests named AC-004.4).

## Issues
None blocking.

Informational:
1. [`frontend/src/features/feedback/mocks/handlers.ts:9-17`] The 14 Published ids are copied from the search mocks on
   purpose (a feature may not import another feature's mocks). The copy can drift. Not a spec violation.
2. [`GiveFeedbackModal.test.tsx:150`] The AC-003.5 test is slow on a cold run (it timed out once at 30 s). If CI shows
   flakes, raise its timeout or split it. CI passed on #132 and main is green at `03ec8469`.

## Assumptions made
- Task 17 has an earlier review inside the combined file `task-16-17-ticket-feedback-review.md`. I counted this as
  attempt 2 and used the slug-named file `task-17-give-feedback-connect-review-2.md`. If the user wants the earlier
  file to be the only record, treat this as a re-evaluation and keep `attempt: 1`.
- The task text points to PR #132 squash `b517aa44`, which holds the backend Feedback API (STORY-008), not the
  frontend. I judged the current frontend files and the backend Feedback tests named by `trace`.

## Test Report
See `task-17-give-feedback-connect-test-report.md`.
