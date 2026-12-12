---
module: knowledge-gap
feature: web-error-tests (PR 521, KAN-552, test-only)
task: n/a
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: tsolve-reviewer
---

# Review: knowledge-gap, PR 521 (web server-error tests)

## Summary
APPROVE. Test-only change to `AssignKnowledgeGapModal.test.tsx`, `RenameKnowledgeGapModal.test.tsx` and `CloseKnowledgeGapModal.test.tsx`. It adds the server error codes of AC-004.x, AC-005.x and AC-007.x to the web tests of AC-010.7. The three files ran green here: 3 files, 44 tests, 0 failures (`npx vitest run`, log in the scratchpad). No test breaks the frontend testing rules. The findings below are Low and Info only. None blocks merge.

## Criteria
| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | The components do what the tests assert. Rename without `fieldErrors` goes through the `MSG01` branch (`RenameKnowledgeGapModal.tsx:38`). Close with `fieldErrors` goes through `form.setFields` (`CloseKnowledgeGapModal.tsx:255`). `MSG_NEW_KG_3` is set on the field (`:264`). 409, 404 and 500 go through `showMessage`. |
| Completeness | pass | AC-010.7 lists MSG01, MSG02, MSG04, MSG06, MSG08 and `MSG_NEW_KG_1..3`. After this PR each dialog has tests for its reachable codes. Remaining gaps are listed as findings. |
| Correctness | pass | 44 of 44 pass. Texts come from `msg()` (the catalog). No `{Enter}`. Dialog queries use `getByRole` with a name. |
| Integration | pass | The MSW overrides use `server.use`. `src/test/setup.ts:150` calls `resetHandlers()` after each test, so nothing leaks. |

## Traceability
`sdd.ts trace knowledge-gap STORY-004 STORY-005 STORY-007` shows 19 of 19 criteria with a test. All of them are backend tests. The web criterion AC-010.7 is covered by the tests in this PR.

## Issues
1. LOW, `AssignKnowledgeGapModal.test.tsx:334`, `CloseKnowledgeGapModal.test.tsx:561` and the other new `screen.getByRole('dialog', { name })` lines (Rename about 225, 260). The assertion "keeps the dialog open" cannot fail. `isOpen` is a fixed prop and `onClose` is a `vi.fn()`, so the dialog stays in the DOM whatever the component does. The assertion that matters is `expect(onClose).not.toHaveBeenCalled()`, which already existed. Fix: remove these lines, or rename the tests to drop "keeps the dialog open". They add noise and give false confidence.
2. LOW, `AssignKnowledgeGapModal.test.tsx:309` and `RenameKnowledgeGapModal.test.tsx:235`. The 409 `MSG_NEW_KG_2` rows partly duplicate the existing closed-topic tests (`AssignKnowledgeGapModal.test.tsx:286`, `CloseKnowledgeGapModal.test.tsx:458`). Those use a seeded closed topic and the real MSW handler. The new rows force the 409 on an open topic. This is still valid for the Rename dialog, which had no 409 test. No change needed. It just costs a few seconds per run.
3. LOW, `calls` assertions (all three files). `expect(calls).toBe(1)` is read after the error text appears. It would catch an automatic retry or a double submit that already happened. It cannot catch one that arrives later. The `submitting` ref guard is what protects against double submit, and the tests do not exercise a second click. This is acceptable for "one request". Do not describe it as a double-submit test.
4. INFO, Close tests at `CloseKnowledgeGapModal.test.tsx:475` and `:506`. The new `MSG01` and `MSG_NEW_KG_3` server cases use the Solution tab. The existing `MSG_NEW_KG_3` server test at `:435` uses Paste a link. Both are legitimate. The error is set on `activeFieldName(activeTab)`, so one test per tab would pin that mapping better. Optional.
5. INFO, gaps against the spec (not introduced by this PR). Assign has no web test for a server 400 `MSG01` with `fieldErrors` (AC-004.5). Close has no test for a 400 `MSG01` without `fieldErrors`. Rename has no 403 row in the `it.each` (a separate MSG08 test exists at `:140`). The generic `showMessage` path covers these, so they are low risk.

Flakiness: no fake timers and no `{Enter}`. Dialog animations are not asserted on. The `getComputedStyle` "Not implemented" warnings are jsdom noise, present before this PR. The toast assertions use `findByText` (async), which is stable. Toast text from an earlier `it.each` row could be found twice only if it stayed in the DOM. The 44 passes show it does not.

## Test Report
`cd frontend && npx vitest run src/features/knowledge-gap/components/{Assign,Rename,Close}KnowledgeGapModal.test.tsx` gives Test Files 3 passed, Tests 44 passed, duration 24.9s. The developer reports the full suite at 2320 passing. I did not re-run it.

## Assumptions made
- The `isOpen` fixed-prop observation (Issue 1) is judged from the test code. I did not mutation-test the components.
