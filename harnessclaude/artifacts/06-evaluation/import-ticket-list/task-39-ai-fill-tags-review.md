---
module: import-ticket-list
feature: ai-fill-tags
task: 39
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 39: AI tags and findings

## Summary
Commit `576eb371` (repo `default`), judged as the code stands at HEAD `5c24a6d5`, with `main` (`cc84f99e`) merged in.

The rows list and both popups show the AI tags and the number of findings. The popup of an AI-drafted row shows the draft in editable fields, with the findings above them. The row is read again each time its popup opens, so the fields never start from an old copy. No critical issue. **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | The five marks of AC-019.5 are in `AiFillTags.tsx:41-59`, through `StatusTag`. The finding and "AI could not check" texts match AC-019.6 (`:62-88`). |
| Completeness | pass | AC-019.5 and AC-019.6 have tests that check them, in the list, the editable popup and the read-only popup. |
| Correctness | pass | The open popup is not read again by itself, so what the Project Manager writes is kept (`useImportPreview.ts`, `useImportPreviewRow`). Findings are rendered as text, never as HTML. |
| Integration | pass | Opening an AI-drafted row refreshes the Summary and the rows, so the not-opened count follows. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace import-ticket-list STORY-018 STORY-019` → `24/24 acceptance criteria have a test`. The tests of this task's criteria were opened and read:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-019.5 | `AiFillTags.test.tsx:23,33,42,49,132,234`: each tag, the icon with its count, nothing on an untouched row, list and popups | PASS |
| AC-019.6 | `AiFillTags.test.tsx:58,83,88,132,154,234`: kind, section and excerpt; the not-checked line; fields filled with the draft; the row is read again | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. [Info] Shared files changed: `frontend/src/shared/ui/StatusTag/status-tags.ts` and its test. `frontend/AGENTS.md` rule 10 asks for the FE Lead's review. This is a pull request step, not a code fix.

## Assumptions made
- For a finding of kind `OTHER`, the popup shows the label AI gave it, or "sensitive data" when there is none. The spec does not say what `<kind>` is in that case.
- The section is called "Scope", the name of the popup's field, for `SCOPE_OF_APPLICABILITY`.
- The failing `HttpMetricsLabelIT` does not count against this task: it also fails on `origin/main` without these features (see the test report).

## Test Report
See `task-39-ai-fill-tags-test-report.md`. Frontend checks all exit 0 (2375/2375 tests). Backend `mvn verify` exits 1 on one test outside this module, `HttpMetricsLabelIT` (BUG-492, open); 4928/4928 unit tests and 1544/1545 integration tests pass.
