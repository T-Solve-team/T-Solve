---
module: knowledge-gap
feature: kg-web-shell
task: 16
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 16: Web — feature shell, route, menu, messages and mocks

PR 504, branch feat/KAN-552-knowledge-gap-web-shell, range `99a675cb..HEAD -- frontend` (17 files, +1191/-5). The worktree is clean at HEAD.

## Summary
The change adds the `knowledge-gap` feature folder (`index.ts`, `routes.ts`, two placeholder pages, `mocks/{data,state,handlers}.ts`), two routes
(`/knowledge-gaps`, `/knowledge-gaps/:gapId`) limited to PROJECT_MANAGER, TICKET_RESOLVER and KNOWLEDGE_MANAGER, the "Knowledge gaps" menu entry for
those three roles, three paths in `paths.ts`, and `MSG_NEW_KG_1` to `MSG_NEW_KG_4` in the catalog. It edits exactly the shared files that design.md (web
section) and Task 16 list, and no others. Each message text matches spec.md lines 338-341 character for character. The MSW handlers answer through the
generated `*.msw.ts` factories (`getResponse([getXMockHandler(body)], request)`), with the guards and error codes of STORY-003 to STORY-007 written by hand.
Nothing from Tasks 17 to 21 is present: the pages are `Empty` placeholders, with no hooks, components, filters, dialogs or dialog search handlers.
`frontend/src/shared/api/generated` is untouched (`git diff --stat 99a675cb..HEAD -- frontend/src/shared/api` is empty). No blocking finding.

I did not re-run the full suite, as the card says. I ran the related files: knowledge-gap (handlers.test), `menu-config.test.ts`, `src/app/router/*`
(route-table, routes) and `catalog.test.ts`. Result: 11 files, 362 tests, all passed (log in the scratchpad, `kg16.log`).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table below. |
| Completeness | pass | Task 16 scope is complete. AC-010.2 to AC-010.9 belong to Tasks 17 to 21 and are not built here, as planned. |
| Correctness | pass | Related tests green (362). Tests read against the spec; see Issues 1 to 3 (informational). |
| Integration | pass | `FEATURE_MOCKS` and `featureRoutes` entries follow the existing pattern; `routes.test.tsx` Resolver menu (4 items, "Knowledge gaps" second) matches menu-config; the notification mock links `e0001` and `e0002` resolve to seeded topics. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-010.1 PM, TR or KM sees menu entry "Knowledge gaps" opening `/knowledge-gaps` | PASS | `menu-config.ts` `KNOWLEDGE_GAPS` in TR, PM and KM menus only; test `AC-010.1 shows "Knowledge gaps" opening /knowledge-gaps for PM, TR and KM only` (also checks Employee and Admin do not get it, and a multi-role user gets one entry); `AC-010.1 highlights ... on a detail path`; route guards by role in `routes.ts`, rows in `route-table.test.tsx` |
| 2 | AC-010.10 MSW serves the Interface Contracts endpoints with seeded topics of two Departments, one No Department, closed, reopened, and the errors of STORY-003 to STORY-007 | PASS | `handlers.ts` covers all 7 operationIds (list, departments, assignees, detail, assign, rename, close); `seedKnowledgeGaps` has IT and HR, a No Department topic, closed, reopened (with `previousLink`) and overdue; errors 400 MSG01/MSG02/MSG06/`MSG_NEW_KG_1`/`MSG_NEW_KG_3`, 401 MSG07, 403 MSG08, 404 MSG04, 409 `MSG_NEW_KG_2`; 8 tests named `AC-010.10 ...` in `handlers.test.ts` |
| 3 | AC-010.2 to AC-010.9 | N/A (later tasks) | Tasks 17 to 21; `sdd.ts trace` shows them uncovered, which is expected at this point (see Traceability) |
| 4 | Messages `MSG_NEW_KG_1` to `MSG_NEW_KG_4` with the spec's texts (spec.md 338-341) | PASS | `catalog.ts` 348-355 equals the spec text; `catalog.test.ts` checks each entry and the "no other code" list |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-010` → `1/10 acceptance criteria have a test`: AC-010.10 covered by
`frontend/src/features/knowledge-gap/mocks/handlers.test.ts`; AC-010.1 to AC-010.9 show ✗.
- AC-010.1: the test exists (`frontend/src/app/layout/menu-config.test.ts`, named with the AC id) but sits outside the module's `paths`, so the tool misses it (Issue 1).
- AC-010.2 to AC-010.9: no tests yet; Tasks 17 to 21 own them (AC-010.2/.3/.8/.9 Task 17, AC-010.4 Task 18, AC-010.5/.7 Task 19, AC-010.6 Task 20). This is not a Task 16 gap: Task 16's own test list is AC-010.10 and AC-010.1 only. The module cannot pass `completed` until those tasks land.

## Checks against the frontend guidelines
- Feature layout (01 §4): `index.ts` exports only `knowledgeGapRoutes`; other code imports the feature through it. `src/mocks/handlers.ts` imports `@/features/knowledge-gap/mocks/handlers`, the same as every other feature.
- Routing and guards (08): both routes declare `roles`, `title`, and a `lazy` import; roles equal the spec's three; the route table test lists both routes with those roles.
- Shared-file rules (02): only the files named in the design's shared list are edited, each by one small addition. Only `src/shared/routing/paths.ts` and `src/shared/messages/catalog.ts` carry provisional-code comments pointing at the story.
- Messages: texts come from the spec; the catalog comment says "provisional until System_Messages numbers them"; no invented text. The placeholder pages show only the title "Knowledge gaps" (the menu label), no invented copy.
- MSW: handlers use the generated factories; routes `/departments` and `/assignees` are registered before `/:gapId`, so they are not swallowed by the param route; each mock handler is reset through `resetMockData` (`state.ts`), as `src/test/setup.ts` expects.
- Test naming: every changed test names its AC id (`AC-010.1`, `AC-010.7 AC-010.8`, `AC-010.10`, `AC-004.1`).
- Security and accessibility basics: no HTML rendering, no `dangerouslySetInnerHTML`, no user-supplied URLs (AC-010.9 is for Tasks 17/18). Menu entries use the shared menu with a text label and an Ant Design icon; the route is role-guarded in the router, not only hidden in the menu.

## Issues
All informational; none blocks.

1. `harnessclaude/manifest.yaml` (module `paths` for knowledge-gap) — `sdd.ts trace` cannot see `frontend/src/app/layout/menu-config.test.ts`, so AC-010.1 reads as uncovered although the test exists and is named. Fix: add `frontend/src/app/layout/menu-config.test.ts` (or the folder) to the module's trace paths, or accept the ✗ for this one criterion. No code change.
2. `frontend/src/features/knowledge-gap/pages/KnowledgeGapsPage.tsx:5` and `KnowledgeGapDetailPage.tsx:5` — the placeholder renders only an `Empty` with secondary text and no heading, so the page has no `h1` for screen readers. Fix: Tasks 17 and 18 should render a page heading (the two pages are replaced there); nothing to do in this PR.
3. `frontend/src/shared/routing/paths.ts:44-48` — `knowledgeGapDetail` and `issueAssistDetail` have no direct unit test (the detail path is exercised through the route-table row and the `selectedMenuPath` test; `issueAssistDetail` is used first by Task 18). The Issue Assist link 404s until triage builds `/issue-assist/<key>`, as design.md (iteration-1, shared files table) records. Fix: Task 18's AC-010.4 test should assert the encoded link; no change here.

## Judgment calls (not settled by the spec)
- Catalog types: `MSG_NEW_KG_1` is `field`, `MSG_NEW_KG_2` to `MSG_NEW_KG_4` are `inline`. The spec gives the texts only, not the display type. This is consistent with `MSG_NEW_CHATBOT_1` and with AC-010.7 (message shown in the dialog with input kept), so I accept it; Task 19/20 should confirm when the dialogs use them.
- Menu position: "Knowledge gaps" is second for Resolver and PM, and second for KM (between Wiki and Knowledge Chatbot). The design does not state an order; the choice is harmless and tested.
- The mock calls `getMe()` to read the session for role and scope, as `jira-integration/mocks/handlers.ts` does; accepted as the existing pattern.

## Test Report
Developer's local checks (card): format:check, lint, typecheck, test (2226), build all pass. My re-run of the related files: `npx vitest run src/features/knowledge-gap src/app/layout/menu-config.test.ts src/app/router src/shared/messages/catalog.test.ts` → 11 files, 362 tests passed, 0 failed. The generated API folder has no diff. No flaky tests seen. No coverage threshold in the spec for this task.
