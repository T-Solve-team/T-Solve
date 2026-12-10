---
module: knowledge-gap
feature: kg-web-assign-rename
task: 19
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 19: Web — Assign and Rename dialogs

PR 507, branch feat/KAN-552-knowledge-gap-web-assign, range `f5700a76..HEAD -- frontend` (7 files, +1056/-13). Verdict APPROVE: no blocking finding; one Medium and three Low findings below.

## Summary
`KnowledgeGapDetailPage` shows "Assign" (primary, open topics only) and "Rename" (open or closed) to PROJECT_MANAGER / KNOWLEDGE_MANAGER users and renders both modals only for them; Ticket Resolvers see neither. `AssignKnowledgeGapModal` has an assignee `Select` fed by `useSearchKnowledgeGapAssignees` (query enabled only while open, `keepPreviousData`, `notFoundContent` MSG04, `ErrorState` with retry on a load failure) and a required `DatePicker` that disables and rejects dates before today in the Workspace zone (`APP_TIME_ZONE`). `RenameKnowledgeGapModal` has a trimmed 1-120 character title with a counter that does not truncate pasted text. Both use `handlesOwnErrors`, a `useRef` guard plus `isPending` against a double submit, and on success set the detail cache, show MSG05 and invalidate list and detail. No Task 20-21 code. `src/shared` and `shared/api/generated` have no diff.

I did not rerun the full suite (card). Related run: `npx vitest run src/features/knowledge-gap` → 5 files, 49 tests passed.

## Criteria
| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table. |
| Completeness | pass | AC-010.5 and AC-010.7 for Assign and Rename built. AC-010.6 (Close) is Task 20. |
| Correctness | pass | 49 tests green; every error path in the code is correct on reading. Test gaps are Low (Issues 2-3). |
| Integration | pass | Generated hooks used through `@/shared/api`; query keys from the generated helpers; `shared/forms`, `shared/messages`, `shared/ui` reused. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-010.5 "Assign" for users who may assign (PM/KM, open topic) | PASS | `KnowledgeGapDetailPage.tsx` `canAssign`; page test 'shows Assign and Rename to PM and KM on open topics, hides Assign when closed, hides both from Ticket Resolvers' |
| 2 | AC-010.5 assignee search (AC-004.4) | PASS | `useKnowledgeGapAssigneeSearch`; modal test 1 types "bao", picks the option. The server caps at 20 and the API has no `limit` parameter. |
| 3 | AC-010.5 required due date no earlier than today | PASS | `DUE_DATE_RULES`, `disabledDate`; test 2 (MSG01 for both fields, past date gives MSG_NEW_KG_1, no request) |
| 4 | AC-010.5 "Rename" with 120-character limit | PASS | `rules.maxLength('Title', 120)` + `count.max`; rename test 2 (paste over 120 gives MSG02, text not cut) |
| 5 | AC-010.7 MSG_NEW_KG_1 (400), input kept | PASS | assign test 'MSG_NEW_KG_1 from the server' sets the error on the `dueDate` field |
| 6 | AC-010.7 MSG08 (403, assignee-only PM), input kept | PASS | assign and rename tests, plus the page test; shown by `showMessage` |
| 7 | AC-010.7 MSG_NEW_KG_2 (409), input kept | PASS | assign test 'topic is closed' |
| 8 | AC-010.7 MSG02 from the server, input kept | PASS | rename test 'server MSG02', with `max_length` 120 |
| 9 | AC-010.7 MSG01 from the server | PASS (code), no test | Assign: `applyApiErrors`; Rename: explicit branch. Issue 2. |
| 10 | AC-010.7 MSG06 (400 not-eligible assignee) | PASS (code), no test | goes to `showMessage` toast, input kept. Issue 2. |
| 11 | AC-010.7 MSG04 (404) | PASS (code), no test | same path. Issue 2. |
| 12 | MSG05 on success, list and detail refreshed | PASS | hook `onSuccess`; modal tests 1 and rename test 1 check invalidation; page test checks the heading and Details refresh |
| 13 | Edge 21 one request per Save | PASS | modal test 3 (Save disabled, `aria-busy`, Cancel ignored while pending, `calls === 1`) |
| 14 | Edge 36 dialog keeps input on error | PASS | tests 5-7 |
| 15 | Texts from the catalog / spec | PASS | MSG01, MSG02, MSG04, MSG05, MSG08, MSG_NEW_KG_1 via `msg`; no free error copy |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-010` → `8/10 acceptance criteria have a test`. AC-010.5 and AC-010.7 are covered by the two modal tests and `KnowledgeGapDetailPage.test.tsx`. AC-010.1 ✗ (its test is in `menu-config.test.ts`, outside the trace paths; known). AC-010.6 ✗ (Task 20).

## Checks against the frontend guidelines
- 09 forms: `FormModal` + `FormField` + `rules.*`, `applyApiErrors` first, then field fallback, then toast; Save disabled via `isSubmitting`; the form clears on close.
- 06 data layer: generated hooks, `meta.handlesOwnErrors`, 401 left to the global handler (`isUnauthorizedError`), `ErrorState` with retry for the search.
- 05 / 07: components in `components/`, hook in `hooks/`, only shared UI; labels "Assign", "Rename", "Save", "Assignee", "Due date", "Title" are the SRS button / field names.
- Role gate uses `useSession().hasAnyRole`; the plan decision (no `canManage` flag, rely on 403 MSG08 for the assignee-only PM) is followed.
- `fireEvent(dialog, new Event('webkitAnimationEnd'))` in `KnowledgeGapDetailPage.test.tsx:355`: justified. jsdom does not run antd's leave animation, so the dialog never unmounts; the same call is used in `GiveFeedbackButton.test.tsx:141`, `GiveFeedbackModal.test.tsx:67` and `WorkspaceSettingsPage.test.tsx:47`. The test first waits for `ant-zoom-leave-active`, so it proves the close was requested.

## Issues
1. **Medium (non-blocking)** — `AssignKnowledgeGapModal.tsx` `onSearch={setSearch}` / `useKnowledgeGapAssigneeSearch` — every keystroke changes the query key and sends a request (no debounce). The repo precedent is a 300 ms delay (`AddMemberModal.tsx:14,41`, jira-integration AC-002.10). The spec and the guidelines set no delay for this search, so it does not fail. Fix: debounce `search` by about 300 ms before it reaches the hook, and add a test that fast typing sends one request.
2. Low — the tests do not exercise the server answers MSG01 (both dialogs), MSG06 (Assign) and MSG04 (both), although AC-010.7 names them. The code path is the shared `applyApiErrors` / `showMessage` branch, so the risk is small. Fix: add one parameterized test per dialog that returns each problem and asserts the message and the kept input.
3. Low — `AssignKnowledgeGapModal.tsx:111-126` — after a 409 `MSG_NEW_KG_2` or 404 `MSG04` the detail is not refetched, so the "Assign" button stays on a topic that is now closed or gone. Spec silent; optional fix: invalidate the detail query on those two codes.
4. Informational — assignee display falls back to `gap.assignee.name` only (no email) for the current assignee, and the option label for found accounts is "Full name (email)"; both are display choices the spec does not settle. Accept.

## Judgment calls (not settled by the spec)
- "Rename" is offered for closed topics too (AC-007.1 says "sees a topic", no status limit); "Assign" only for open ones (AC-004.7).
- MSG08 / MSG04 / MSG_NEW_KG_2 have catalog type `inline` but are shown as an error toast through `showMessage` because the dialog has no inline slot for them; consistent with the plan ("relies on the 403 MSG08 toast").
- Debounce (Issue 1): accepted without; the user may want it before merge.

## Test Report
Developer's checks (card): format:check, lint, typecheck, test (2267), build pass. My run: `npx vitest run src/features/knowledge-gap` → Test Files 5 passed, Tests 49 passed (log in the scratchpad; only the jsdom `getComputedStyle` notice appears). `git diff f5700a76..HEAD -- frontend/src/shared` is empty.

Proposed status: `kg-web-assign-rename` → `passing` (the card did not ask me to change it).
