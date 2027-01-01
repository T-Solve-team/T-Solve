---
module: jira-app
date: 2026-12-14
iteration: 3
total_tasks: 8
owner: Dev
---

# Tasks: jira-app — iteration 3 (KAN-554 part 1)

Spec: `artifacts/03-modules/jira-app/spec.md` (approved 14/12, 54d1e889) · Design:
`artifacts/04-plans/jira-app/iteration-3/design.md` (master: `artifacts/04-plans/jira-app/design.md`). Backend package
`backend/src/main/java/vn/tsolve/jiraapp/` (below: `jiraapp/`), tests in `backend/src/test/java/vn/tsolve/jiraapp/`
(below: `test/jiraapp/`); Forge in `jira-app/TSolve_JiraApp/` (below: `forge/`). Test first: each task starts with
failing tests whose names cite the AC id (`…_AC_015_2`) or the edge row (`…_E7`). Backend tasks end with
`mvn spotless:apply` and the targeted tests green (`mvn verify` runs on the PR's CI); Forge tasks with `npm test` and
`forge lint` in `forge/`; a contract change with `npm run generate:api` in `frontend/` leaving no diff. One feature per
commit, branch `feat/KAN-554-jira-app-issue-panel`.

Order: triage Task 12 and ticket-review Task 31 (their modules' task files) → 35 → 36 → 37 → 38 → 39 → 40; Task 41 has
no dependency and may go first. Dependency outside KAN-554: `asked_before` on `suggestion_result` comes with tracker
KAN-543 Task 37; until it is on `main`, `askedFirst` is false and Task 35 tests it with a stubbed port.

## Task 35: Panel contract and the AI reply part on the server

**Story:** STORY-015, STORY-008
**Feature:** panel-issue-assist-backend
**Description:** OpenAPI first: `IssuePanel` gains `solutionScope` and `issueAssist` (`IssueAssistPart`, `AiReply`,
`SourceSolution`; design "Interfaces"). `SolutionFormTicketService.findPanelTicket(issueKey)` gives status and Solution
scope (AC-008.10). New port `SuggestedSolutionReader` + ticket-backed impl (`TicketOpenAccess.mayOpen`, PUBLISHED or
NEEDS_UPDATE). New `IssueAssistPanelReader` builds `IssueAssistPart` for a member from triage `IssueAssistPanel.detail`,
the reader, `AskConversationLinks.exists` (Task 36's port; a stub until then) and the Workspace origin + `detailPath`;
any exception → `unavailable`.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `jiraapp/dto/IssuePanelResponse.java`, `jiraapp/service/impl/JiraAppSolutionServiceImpl.java`, `backend/src/main/java/vn/tsolve/ticket/service/SolutionFormTicketService.java` (+ impl)
- Create: `jiraapp/dto/IssueAssistPart.java`, `jiraapp/dto/AiReply.java`, `jiraapp/dto/SourceSolution.java`, `jiraapp/service/SuggestedSolutionReader.java`, `jiraapp/service/impl/TicketSuggestedSolutionReader.java`, `jiraapp/service/impl/IssueAssistPanelReader.java`
- Generated: `frontend/src/shared/api/generated/**`
- Test: `test/jiraapp/service/impl/JiraAppSolutionServiceImplTest.java`, `test/jiraapp/service/impl/IssueAssistPanelReaderTest.java`, `test/jiraapp/service/impl/TicketSuggestedSolutionReaderTest.java`, `test/jiraapp/controller/JiraAppSolutionControllerTest.java`
**Tests:** AC-008.10 scope with PUBLISHED only; AC-015.1 `detailUrl` (null origin → none); AC-015.2 reply with time,
comment id, 0.876 → 88, source title and URL; E5 time or id missing → no reply; AC-015.3 `needsUpdate`; AC-015.4 / E4 no
id or title when not openable; AC-015.15 `askedFirst`, `hasAskLog`; AC-015.13 null for a non-member (E1), without a
result (E2), `unavailable` when triage throws (E3); AC-008.16 unmatched account → `linked` false; AC-015.14 logs.
**Dependencies:** triage Task 12
**Estimated size:** medium

---

## Task 36: Conversation id, issue links and the conversation log (backend)

**Story:** STORY-010, STORY-015
**Feature:** ask-conversation-link-backend
**Description:** Changeset (chatbot, change asked): `chatbot_answer.conversation_id UUID NULL` + index, table
`ask_conversation_issue (conversation_id, jira_issue_key, linked_at, PK both)`. Chatbot port `AskConversationLinks`
(`link`, `exists`, `answersOf`) + impl. `JiraAppQuestionRequest` gains required `conversationId`; the Ask job stores it
with the answer (AC-010.3). New `POST /api/v1/jira-app/questions/conversations/{conversationId}/issues` (`{issueIds}`,
1–20 numeric) — per id read `project,reporter` with the Workspace's connected account, link only when project = FIT
project, reporter = FIT principal and the conversation has answers of that site and project; 204 (AC-010.21). New
`GET /api/v1/jira-app/issues/{issueKey}/ask-log` for members (AC-015.16–015.18).
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/0xx-chatbot-ask-conversation-links.sql` (renumber at merge), `backend/src/main/java/vn/tsolve/chatbot/service/AskConversationLinks.java` (+ impl, repository), `jiraapp/controller/JiraAppAskLogController.java`, `jiraapp/dto/ConversationIssuesRequest.java`, `jiraapp/dto/AskLogEntry.java`
- Modify: `db.changelog-master.xml`, `jiraapp/dto/JiraAppQuestionRequest.java`, `jiraapp/service/impl/JiraAppQuestionServiceImpl.java`, `jiraapp/controller/JiraAppQuestionController.java`, `frontend/openapi/tsolve-api.yaml`
- Generated: `frontend/src/shared/api/generated/**`
- Test: `test/jiraapp/controller/JiraAppAskLogControllerTest.java`, `test/jiraapp/service/impl/JiraAppQuestionServiceImplTest.java`, `backend/src/test/java/vn/tsolve/chatbot/repository/AskConversationLinksIT.java`
**Tests:** AC-010.3 the id is required and stored; AC-010.21 links a matching issue, skips another project or another
reporter (E7), an unknown or foreign conversation (E8), Jira unreachable (E14); twice → once (E9); two ids → both (E10);
21 ids or `12a` → 400 (E11); AC-010.22 no asker account stored; AC-015.16 oldest first with outcome and sources;
AC-015.18 non-member 403 (E12), no log 404 MSG04; AC-015.14 no text in logs.
**Dependencies:** none (Task 35 uses its port)
**Estimated size:** medium

---

## Task 37: Review feedback and status texts in the panel (Forge)

**Story:** STORY-008
**Feature:** panel-review-feedback-ui
**Description:** `IssuePanel.jsx`: the AC-008.1 text, no link or button; Published + `Scope: …`; feedback read for
CHANGES_REQUESTED, REJECTED, NEEDS_UPDATE, UNPUBLISHED; texts of NEEDS_UPDATE, NEW_VERSION_OPEN, UNPUBLISHED; fallbacks;
Expired; no form button for these. Texts in `panelTexts.js`, codes in `messages.js`.
**Files:**
- Modify: `forge/src/frontend/panel/IssuePanel.jsx`, `forge/src/frontend/messages.js`
- Create: `forge/src/frontend/panel/panelTexts.js`
- Test: `forge/src/frontend/panel/IssuePanel.test.jsx`, `forge/src/frontend/messages.test.js`
**Tests:** AC-008.1, AC-008.10 each scope, AC-008.12, AC-008.13 both forms, AC-008.14, AC-008.15 fallback; AC-008.7 and
AC-008.9 still shown.
**Dependencies:** Task 35, ticket-review Task 31
**Estimated size:** small

---

## Task 38: The AI reply part in the panel (Forge)

**Story:** STORY-015
**Feature:** panel-issue-assist-ui
**Description:** `IssueAssistPart.jsx` below the status part: `AI replied · {time}` with "View comment"
(`router.open('/browse/{key}?focusedCommentId={id}')`); `Source {title} · {n}%` (title opens `ticketUrl`) with
"May be outdated", or `Restricted source · {n}%`; `Asked T-Solve first` with "View conversation log" when `hasAskLog`;
"Open in T-Solve"; MSG06 when `unavailable`. Times `dd/MM HH:mm` in the user's Jira time zone.
**Files:**
- Create: `forge/src/frontend/panel/IssueAssistPart.jsx`, `forge/src/frontend/panel/IssueAssistPart.test.jsx`
- Modify: `forge/src/frontend/panel/IssuePanel.jsx`, `forge/src/frontend/panel/panelTexts.js`
**Tests:** AC-015.1, 015.2, 015.3, 015.4, 015.13 (no part; MSG06), 015.15 (with and without log), 015.19 (a `<b>` in a
title shows as text).
**Dependencies:** Task 35
**Estimated size:** small

---

## Task 39: Send the conversation id and link the created issues (Forge)

**Story:** STORY-010
**Feature:** ask-conversation-link-forge
**Description:** `AskTsolvePage.jsx`: `conversationId` from `crypto.randomUUID()` once per page open; `askQuestion`
sends it (AC-010.3); `CreateIssueModal` `onClose` reads `payload[].issueId` and, when connected and not empty, calls
`linkConversationIssues` and ignores its failure (AC-010.20, AC-010.22). Update the "nothing comes back" comment.
**Files:**
- Modify: `forge/src/frontend/askTsolve/AskTsolvePage.jsx`, `forge/src/frontend/api/tsolveClient.js`
- Test: `forge/src/frontend/askTsolve/AskTsolvePage.test.jsx`, `forge/src/frontend/api/tsolveClient.test.js`
**Tests:** AC-010.3 the same id on every question of one page, a new one on remount; AC-010.20 one id, two ids (E10),
empty payload → no call; not connected → no call (E13); AC-010.22 / E6 a rejected call shows nothing.
**Dependencies:** Task 36
**Estimated size:** small

---

## Task 40: The conversation log modal (Forge)

**Story:** STORY-015
**Feature:** ask-log-modal
**Description:** `AskLogModal.jsx` opened by "View conversation log": `getAskLog(issueKey)`, a list oldest first —
question and time, then the answer text with sources labelled as on the Ask page, or MSG109 / MSG_NEW_5–7 for the other
outcomes; MSG06 when the call fails (AC-015.17).
**Files:**
- Create: `forge/src/frontend/panel/AskLogModal.jsx`, `forge/src/frontend/panel/AskLogModal.test.jsx`
- Modify: `forge/src/frontend/panel/IssueAssistPart.jsx`, `forge/src/frontend/api/tsolveClient.js`
**Tests:** AC-015.16 order, outcomes and sources; AC-015.17 failure; AC-015.19 plain text.
**Dependencies:** Task 36, Task 38
**Estimated size:** small

---

## Task 41: Remote operations and retiring the T-Solve account page (Forge)

**Story:** STORY-008, STORY-013
**Feature:** retire-account-page
**Description:** `manifest.yml`: remote `tsolve-backend` gains `operations: [storage, compute]` and
`storage.inScopeEUD: true` (BUG-466: without `compute`, `invokeRemote` from the issue-created function fails with
`INVALID_REMOTE_ERR`); remove `jira:globalPage` `tsolve-account-settings` and resource `account-settings`; delete
`src/frontend/accountSettings/`; remove `getAccountLink` / `linkAccount` and the panel's `settingsPagePath` import.
Stage only these hunks (E15). `forge deploy` + `forge install --upgrade` on the development site; the production site's
admin re-consents (E16).
**Files:**
- Modify: `forge/manifest.yml`, `forge/src/manifest.test.js`, `forge/src/frontend/api/tsolveClient.js`, `forge/src/frontend/api/tsolveClient.test.js`, `forge/src/frontend/panel/IssuePanel.jsx`
- Delete: `forge/src/frontend/accountSettings/**`
**Tests:** `manifest.test.js`: the remote has `compute` and `storage` with `inScopeEUD`; no `jira:globalPage`; scopes of
AC-013.2 unchanged; no `account-link` call in the client.
**Dependencies:** none
**Estimated size:** small

---

## Task 42: The Reporter answers in the panel (Forge, KAN-353)

**Story:** STORY-016
**Feature:** panel-reporter-answer
**Description:** Branch `feat/KAN-353-…` (backend in PR #623). `tsolveClient.answerSuggestion(issueKey, answer)` →
`POST …/suggestion-answer`. New `ReporterQuestion.jsx` at the top of `IssuePanel.jsx` (linked or not): information
`SectionMessage` titled MSG81, primary "Solved" and default "Not solved" (variant A,
`plans/261219-kan353-panel-answer-designs/`); buttons disabled while the call runs; then a success `SectionMessage`
MSG82 or an information one MSG83; on failure a warning `SectionMessage` with MSG08 / MSG06. Add MSG81–83 to
`messages.js` word for word from `report3-messages.json`. AC-016.5: remember the answer in the panel session and skip the
Done auto-open of `watchDone` for that issue.
**Files:**
- Create: `forge/src/frontend/panel/ReporterQuestion.jsx`, `forge/src/frontend/panel/ReporterQuestion.test.jsx`
- Modify: `forge/src/frontend/panel/IssuePanel.jsx`, `forge/src/frontend/panel/IssuePanel.test.jsx`, `forge/src/frontend/api/tsolveClient.js`, `forge/src/frontend/messages.js`, `forge/src/frontend/background/watchDone.js`
**Tests:** AC-016.1 linked and unlinked; AC-016.2 both answers, buttons disabled; AC-016.3 403 / 409 / 5xx; AC-016.4 no
question; AC-016.5 no form after Solved.
**Dependencies:** tracker Task 13 (PR #623)

## Task 43: Finish respects the issue's security level (BUG-495, KAN-537)

_Was Task 42 on the branch; renumbered when `main` took that number._

**Story:** STORY-004, STORY-012
**Feature:** finish-security-level
**Description:** `JiraAppSolutionServiceImpl.submit` asks `IssueSecurityLevels` before it submits or resubmits: no level
→ DEPARTMENT; a level, or no answer → PROJECT (design "Change 2026-12-16", E17–E19). Branch
`fix/KAN-537-jira-app-solution-security-level`. This task closes BUG-495 in `docs/bug-log.md`.
**Files:**
- Modify: `jiraapp/service/impl/JiraAppSolutionServiceImpl.java`, `docs/bug-log.md`
- Test: `test/jiraapp/service/impl/JiraAppSolutionServiceImplTest.java` (AC-004.16 level and no level, `_BUG_495`; AC-004.17 empty → PROJECT and still submitted; AC-004.18 no transaction active during the read; AC-012.8 resubmission; a non-member causes no Jira call), `test/jiraapp/service/impl/SolutionRewriteJobTest.java` (constructor)
**Dependencies:** ticket-repository Task 42
**Estimated size:** small

---

## Task 44: No Draft when T-Solve closed the issue itself (AC-005.13, KAN-567)

**Story:** STORY-005
**Feature:** no-draft-when-tsolve-closed
**Description:** In `IssueUpdatedServiceImpl.receive`, on a move into Done, read tracker `IssueOutcomes` in the
site's Workspace; outcome SOLVED_AUTOMATICALLY or CLOSED_NO_RESPONSE, or a DUPLICATE_LINKED timeline entry → record
the Done state with no Draft owner (no Draft, no AI draft). A failed read keeps the Draft and logs a warning (design
"Change 2026-12-24", E20–E23). Branch `fix/KAN-567-jira-app-no-draft-when-tsolve-closed`.
**Files:**
- Modify: `jiraapp/service/impl/IssueUpdatedServiceImpl.java`
- Test: `test/jiraapp/service/impl/IssueUpdatedServiceImplTest.java` (`_AC_005_13`, the fewest tests with full
  coverage: Solved automatically, Closed for no response and Duplicate linked → no Draft and no AI draft; a failed
  read → Draft. No result → Draft stays covered by the AC-005.7 test, a move not into Done by the AC-005.9 tests),
  `test/jiraapp/service/impl/IssueUpdatedServiceImplEventTest.java` (constructor)
**Dependencies:** none (tracker `IssueOutcomes` is on `main`)
**Estimated size:** small

---

## Task 45: The checks on Finish (AC-004.11 to AC-004.15, AC-004.19 to AC-004.21, BUG-629, KAN-558)

**Story:** STORY-004
**Feature:** finish-checks
**Description:** Before Finish submits, a job looks for a very close Solution and for sensitive text; the form shows
what it found, and a Resolver may record an existing Solution instead (design "Change 2026-12-25", E24–E27).
Branch `feat/KAN-558-jira-app-finish-checks`.
**Files:**
- Create: `jiraapp/service/SolutionCheckService.java` and its impl, `jiraapp/controller/JiraAppSolutionCheckController.java`
- Modify: `IssueAssistPanelReader`, `JiraAppSolutionServiceImpl.openForm`, `SolutionDraftService.delete`,
  `form/SolutionFormModal.jsx`, `api/tsolveClient.js`, `tsolve-api.yaml`
- Test: `SolutionCheckServiceImplTest`, `JiraAppSolutionControllerTest`, `IssueAssistPanelReaderTest`,
  `SolutionFormModal.test.jsx`, `solutionChecks.test.js`
**Dependencies:** none (the ports of `ai` and `ticket-repository` are on `main`)
**Estimated size:** medium

---

## Later parts of KAN-554 (not in this iteration)

Part 2 (Possible duplicate: "Link as duplicate" / "Not a duplicate") keeps the feature `issue-assist-actions-backend`
pending; part 3 (Reporter's answer, Mark as wrong, status label) gets its tasks when its spec is written.

## Task 46: Pre-uninstall trigger (KAN-731, STORY-017)
- `manifest.yml`: module `preUninstall` with an `endpoint` to `/api/v1/jira-app/uninstalling`; no new scope.
- Risk: the Forge docs allow `endpoint` but show no example. Check on the development site; if Forge does not call it, use a function with `invokeRemote`, as `issue-created`.
- Tests: manifest test if one exists; by hand on the development site (AC-017.4).
- Done: removing the app there makes one call.
