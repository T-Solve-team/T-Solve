---
module: knowledge-gap
feature: kg-web-close
task: 20
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 20: Web — Close dialog

PR 509, branch feat/KAN-552-knowledge-gap-web-close, range `6360088c..HEAD -- frontend` (6 files, +996/-4). Verdict APPROVE: no blocking finding; two Medium and three Low findings below.

## Summary
`KnowledgeGapDetailPage` shows "Close" to PROJECT_MANAGER / KNOWLEDGE_MANAGER users and to the topic's assignee (`session.user.id === gap.assignee?.id`), for open topics only; the modal is mounted only for those users. `CloseKnowledgeGapModal` follows OD4 option C: a "Solution" tab (searchTickets, `status=PUBLISHED`) only when the user has PROJECT_MANAGER or TICKET_RESOLVER, a "Wiki page" tab (searchWikiDocuments) for everyone, and a "Paste a link" tab. Save is disabled until a link is chosen or parsed (`isOkDisabled`), one request per Save (`useRef` guard plus `isPending`), success sets the detail cache, shows MSG05 and invalidates list and detail, errors keep the input. No change in `src/shared` or the generated API (`git diff --stat 6360088c..HEAD -- frontend/src/shared` is empty). The mock data gains 10 Solution targets with ids `5ea70000-...-0003` to `-0012`; they are only used by the knowledge-gap `handlers.ts` (grep), so no other test reads them.

I did not rerun the full suite (card). Related run: `npx vitest run CloseKnowledgeGapModal.test.tsx KnowledgeGapDetailPage.test.tsx` → 2 files, 27 tests passed (log in the scratchpad `t20.log`; only the jsdom `getComputedStyle` notice).

## Criteria
| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table. |
| Completeness | pass | AC-010.6 and AC-010.7 for Close built; STORY-005 server codes handled. |
| Correctness | pass | 27 tests green. Test gaps on the link parser are Medium (Issue 2). |
| Integration | pass | Generated hooks `useSearchTickets`, `useSearchWikiDocuments`, `useCloseKnowledgeGap` through `@/shared/api`; keys from generated helpers; `shared/forms`, `shared/messages`, `shared/ui` reused. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-010.6 "Close" offered where AC-005.1 allows (assignee, PM, KM, open topic) | PASS | `KnowledgeGapDetailPage.tsx` `canClose`; page test 'shows Close to PM, KM and the assignee on open topics, and hides it when closed or not assigned' |
| 2 | AC-010.6 ask for a Published Solution or a Wiki page, no way to close without one | PASS | `isOkDisabled={chosenLink === null}`, `handleSubmit` returns without a link; modal test 'blocks closing without a valid link' (Save disabled, `fireEvent.click` sends 0 requests) |
| 3 | OD4-C Solution search only for PM / TR | PASS | `canSearchSolutions`, tab and query (`enabled`) both gated; test 'hides Solution search from a KM without PM/TR, never calls searchTickets' counts requests to `/search/tickets` = 0 |
| 4 | OD4-C Wiki page choice | PASS | Wiki tab for all roles; test 'lets an assignee search Wiki pages' |
| 5 | OD4-C paste a link, parsed to linkType/linkId | PASS (see Issue 1) | `parseTSolveLink`; tests with an absolute Solution URL and a relative Wiki path |
| 6 | AC-010.7 MSG_NEW_KG_3 (400), input kept | PASS | client validator on the pasted text (no request), server answer set on the active field; test 'shows MSG_NEW_KG_3 from the server and keeps the pasted link' |
| 7 | AC-010.7 MSG_NEW_KG_2 (409), input kept | PASS | test 'shows MSG_NEW_KG_2 when the topic is already closed and keeps the chosen link' |
| 8 | AC-010.7 MSG08 (403), MSG04 (404), MSG06 (500) toast, input kept | PASS | `it.each` over the three statuses |
| 9 | AC-010.7 MSG01 (400 with field) | PASS (code), no test | `fieldErrors` mapped to the active field. Issue 4. |
| 10 | AC-010.7 MSG06 on a failed Solution search with retry | PASS | test 'shows MSG06 with Try again when searching Solutions fails and recovers on retry'. The Wiki search `ErrorState` is the same code, untested. |
| 11 | MSG05 on success, list and detail refreshed | PASS | hook `onSuccess`; modal test 1 checks invalidation; page test checks the detail refresh |
| 12 | One request per Save | PASS | test 'disables Save while pending and sends only one request on duplicate clicks' |
| 13 | Edge 36 dialog keeps input on error | PASS | the three error tests above |
| 14 | Texts from the catalog / spec | PASS | MSG01 (`rules.required`), MSG04, MSG05, MSG06, MSG08, MSG_NEW_KG_2, MSG_NEW_KG_3 via `msg` / `showMessage`; no free error copy |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-010` → `9/10 acceptance criteria have a test`. AC-010.6 ✓ (`KnowledgeGapDetailPage.test.tsx`, `CloseKnowledgeGapModal.test.tsx`), AC-010.7 ✓ (page, assign, close, rename tests). AC-010.1 ✗ is the known one (its test is in `menu-config.test.ts`, outside the trace paths). STORY-005 criteria are backend (Task 11, already reviewed).

## Checks against the frontend guidelines
- 09 forms: `FormModal` + `FormField` + `rules.required`, field errors via `form.setFields`, toast fallback, Save disabled while pending, `handlesOwnErrors`, 401 left to the global handler (`isUnauthorizedError`).
- 06 data layer: generated hooks, generated query-key helpers, `ErrorState` with retry; searches `enabled` only while the dialog is open, on the active tab and with non-empty text; the length is capped at 200.
- 05 / 07 / 03: component in `components/`, hooks in `hooks/`, only shared UI; names follow the Task 19 files.
- Tests cite AC ids in the titles; no `{Enter}` submit (Save is clicked); the only `fireEvent` is the click on a disabled button to prove no request.
- Labels not in the spec: "Solution", "Wiki page", "Paste a link" (tabs and fields) — approved by the user with OD4-C (iteration-1 design, OD4). Dialog title "Close", button "Save" are the SRS names. No other label is invented.

## Issues
1. **Medium (non-blocking)** — `CloseKnowledgeGapModal.tsx:41-69` `parseTSolveLink` — an absolute URL of any host is accepted: `https://evil.example/tickets/<uuid>` becomes a Solution link with that id. No security effect (the server checks the id with `MSG_NEW_KG_3`, and the id is sent, not the URL), but the user is told a foreign link is a T-Solve link, and OD4 says "a T-Solve link". Fix: accept an absolute URL only when `parsed.origin === window.location.origin`, otherwise `MSG_NEW_KG_3`; add a test.
2. **Medium (non-blocking)** — `CloseKnowledgeGapModal.test.tsx` — the parser has two accepted and one rejected case (`/tickets/not-a-uuid`). Untested rejections the code relies on: other host (Issue 1), `//host/tickets/<uuid>`, `javascript:` / `ftp:`, an extra path segment `/tickets/<uuid>/x`, a wrong path `/wiki/<uuid>`, a query or hash on a valid path (accepted by the code, probably wanted). By reading, those are handled correctly (`//` rejected, protocol limited to http(s), anchored regexes, `new URL` normalises `..`). Fix: one `it.each` over these strings for the validator.
3. Low — `CloseKnowledgeGapModal.tsx:204-212` — clearing the search text is ignored (`if (trimmed)`), so the old result list stays visible. Harmless; fix: reset `solutionSearch` / `wikiSearch` to `''` on an empty value (the options are already hidden when the search is empty).
4. Low — tests do not exercise the server MSG01 field answer (AC-010.7 names MSG01), and a 409 `MSG_NEW_KG_2` or 404 does not refetch the detail, so "Close" stays on a topic that is now closed. Same pattern as Task 19 issues 2-3. Optional fix: invalidate the detail on those two codes; add a test for MSG01.
5. Low — `useKnowledgeGapActions.ts` — both searches send a request per keystroke (no debounce; repo precedent 300 ms in `AddMemberModal.tsx`). Spec and guidelines set no delay; same as Task 19 Issue 1. Accept or debounce.

## Judgment calls (not settled by the spec)
- The unknown pasted link is rejected on the client with MSG_NEW_KG_3 and no request. The design (OD4-B text) says "the server checks it"; the spec (AC-005.3) only fixes the server answer. Blocking early matches AC-010.6 ("no way to close without" a valid link) and the server answer is still handled. Accepted.
- Solution search sends `status=PUBLISHED` (AC-005.1 needs a Published Solution) and size 20.
- A Wiki or Solution picked from the search keeps its label while the list changes (`pickedSolution` / `pickedWiki`); display choice.
- MSG04 / MSG08 / MSG_NEW_KG_2 shown as toasts (no inline slot), as in Task 19.
- Edge 36 in the plan covers Assign; Task 20 applies it to Close. Fine.

## Test Report
Developer's checks (card): format:check, lint, typecheck, test (2283), build pass; not rerun. My run: `npx vitest run src/features/knowledge-gap/components/CloseKnowledgeGapModal.test.tsx src/features/knowledge-gap/pages/KnowledgeGapDetailPage.test.tsx` → Test Files 2 passed, Tests 27 passed, 22 s. `git diff 6360088c..HEAD --stat -- frontend/src/shared` is empty. The mock-data additions are read only by `knowledge-gap/mocks/handlers.ts`.

Proposed status: `kg-web-close` → `passing` (the card did not ask me to change it).
