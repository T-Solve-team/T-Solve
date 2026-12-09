# Test Report: ticket-repository — Task 38: update-solution-web (attempt 2)

**Date:** 2026-12-08
**Commands:** not run locally. This machine has no `mvn`, `java`, `node` or `npm`. Evidence is GitHub CI (`gh pr checks 453|457|458`, `gh run list --branch main`) and `bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-013`.

## Results
- Suites NOT re-run locally.
- PR #453 (squash 28882d4f, the task's code), CI run 48106341594: frontend-checks (format, lint, typecheck, build, generate:api diff) passed; frontend-tests 1/4 to 4/4 passed; backend-tests unit plus 4 IT shards passed.
- PR #457 (f7cc16cc, after #454-#456 touched UpdateSolutionButton, TicketDraftEditorPage tests and mocks), CI run 48126099588: frontend-checks and frontend-tests 1/4 to 4/4 passed.
- PR #458 (76cb9ee6, last code commit on main), CI run 48132171286: backend-tests passed; frontend skipped (no frontend change).
- Main after 76cb9ee6: docs-only commits. Main CI runs are green.
- Typecheck: pass (CI) · Lint: pass (CI).

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line coverage | not measured | spec sets none |

## Acceptance Criteria → Tests
```
  ✓ AC-013.13  frontend/src/features/tickets/pages/TicketDraftEditorPage.test.tsx, frontend/src/features/tickets/components/UpdateSolutionButton.test.tsx
  ✓ AC-013.14  frontend/src/features/tickets/pages/TicketDraftEditorPage.test.tsx
trace ticket-repository (STORY-013): 17/17 acceptance criteria have a test
```
Cases: button for the writer, a PM and the D47 assignee; hidden for each open status; shown again after a Rejected version; start error. Editor: copied fields and old reports; Save without required sections; Submit to Pending review; 409 MSG06 on Submit; Abandon cancelled; Abandon confirmed; 403 MSG08 and 404 inline.

## Failures
None in CI.

## Notes
- Untested path (and failing by code reading): the D47 assignee who is not the old writer or a PM opens the editor. The old Ticket is Unpublished, so its detail answers 403 and the reports panel shows an error. The MSW detail handler does no access check, so the suites cannot catch it. See review Issue 1.
- No tests for 403 or 409 on Save or Abandon, or for server field errors on Submit.
- Attempt 1: `task-37-38-versions-pr453-test-report.md`.
