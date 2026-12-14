---
module: jira-app
date: 2026-12-14
iteration: 3
total_tasks: 5
owner: Dev
---

# Tasks: jira-app — iteration 3 (KAN-554)

Spec: `artifacts/03-modules/jira-app/spec.md` · Design: `artifacts/04-plans/jira-app/iteration-3/design.md`
(master: `artifacts/04-plans/jira-app/design.md`). Backend package `backend/src/main/java/vn/tsolve/jiraapp/` (below:
`jiraapp/`), tests in `backend/src/test/java/vn/tsolve/jiraapp/` (below: `test/jiraapp/`); Forge in
`jira-app/TSolve_JiraApp/` (below: `forge/`). Test first: each task starts with failing tests whose names cite the AC
id (`…_AC_015_7`) or the edge row (`…_E7`). Backend tasks end with `mvn spotless:apply` and the targeted tests green
(`mvn verify` runs on the PR's CI); Forge tasks with `npm test` and `forge lint` in `forge/`; a contract change with
`npm run generate:api` in `frontend/` leaving no diff. One feature per commit, branch
`feat/KAN-554-jira-app-issue-panel` (team rule `<type>/KAN-<n>-<module>-<desc>`).

Order: the two pieces of other modules first — ticket-review Task 31 (`jira-feedback-member-codes`) and triage
Task 12 (`issue-assist-panel-service`), in their modules' task files — then 35 → 36 → 37 → 38 → 39. Task 37 needs
only ticket-review Task 31 and Task 35; Task 39 needs nothing and may go first.

## Task 35: Panel contract and the Issue Assist part on the server

**Story:** STORY-015, STORY-008
**Feature:** panel-issue-assist-backend
**Description:** OpenAPI first: `IssuePanel` gains `solutionScope` and `issueAssist` (`IssueAssistPart`,
`SuggestedSolution`; design "Interfaces"). `SolutionFormTicketService.findPanelTicket(issueKey)` returns the status
and Solution scope of the issue's ticket; the panel uses it (AC-008.10). New port `SuggestedSolutionReader` and its
ticket-backed impl (the `ticket` row by public id, `TicketOpenAccess.mayOpen`, PUBLISHED or NEEDS_UPDATE only).
New `IssueAssistPanelReader` (jiraapp) builds `IssueAssistPart` for a member from triage `IssueAssistPanel.detail`,
the reader and the Workspace origin + `detailPath`; Confidence as a whole percentage; any exception → `unavailable`.
`JiraAppSolutionServiceImpl.panel` calls it only for members.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `jiraapp/dto/IssuePanelResponse.java`, `jiraapp/service/impl/JiraAppSolutionServiceImpl.java`, `backend/src/main/java/vn/tsolve/ticket/service/SolutionFormTicketService.java` (+ its impl)
- Create: `jiraapp/dto/IssueAssistPart.java`, `jiraapp/dto/SuggestedSolution.java`, `jiraapp/service/SuggestedSolutionReader.java`, `jiraapp/service/impl/TicketSuggestedSolutionReader.java`, `jiraapp/service/impl/IssueAssistPanelReader.java`
- Generated: `frontend/src/shared/api/generated/**`
- Test: `test/jiraapp/service/impl/JiraAppSolutionServiceImplTest.java`, `test/jiraapp/service/impl/IssueAssistPanelReaderTest.java`, `test/jiraapp/service/impl/TicketSuggestedSolutionReaderTest.java`, `test/jiraapp/controller/JiraAppSolutionControllerTest.java`
**Tests:** AC-008.10 scope with PUBLISHED only; AC-015.1 outcome, Resolver name, `detailUrl` (E15 null origin);
AC-015.2 title, `confidence` 0.876 → 88, sections; AC-015.3 status NEEDS_UPDATE passed; AC-015.4 / E4 no id, title or
sections when not openable; AC-015.5 `duplicateKey` only while open; AC-015.6 / AC-015.10 `resolverMember`,
`markedWrong`; AC-015.13 null for a non-member (E1) and without a result (E2), `unavailable` when triage throws (E3);
AC-008.16 an unmatched account still gets `linked` false; AC-015.14 the log line carries no Solution text.
**Dependencies:** triage Task 12
**Estimated size:** medium

---

## Task 36: Duplicate and wrong-mark endpoints

**Story:** STORY-015
**Feature:** issue-assist-actions-backend
**Description:** OpenAPI first: `POST /api/v1/jira-app/issues/{issueKey}/duplicate/confirm`, `…/duplicate/dismiss`
(no body → 204) and `…/suggestion/wrong-marks` (`{reason, text}` → 201). New `JiraAppIssueAssistController`
(role `JIRA_APP`, key pattern `ISSUE_KEY`) and service methods that go through `JiraIssueAccess.inIssue` (403 MSG08
for a key of no Project, unlinked or non-member) and then call triage `IssueAssistPanel` with the linked Account. The
jira-app exception handler answers `IssueAssistRefusedException` with its status and `{code}`; a 404 refusal as 409
MSG06.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `jiraapp/service/JiraAppSolutionService.java` (or a new `JiraAppIssueAssistService`), the jira-app exception handler
- Create: `jiraapp/controller/JiraAppIssueAssistController.java`, `jiraapp/dto/WrongMarkBody.java`
- Generated: `frontend/src/shared/api/generated/**`
- Test: `test/jiraapp/controller/JiraAppIssueAssistControllerTest.java`, `test/jiraapp/service/impl/JiraAppIssueAssistServiceTest.java`
**Tests:** AC-015.7 confirm → 204, triage called with the FIT's linked Account and the path key; AC-015.8 dismiss →
204; AC-015.9 403 MSG08 (not a Resolver), 409 MSG06 (no open duplicate, E6, E7), 502 MSG06 (tracker, E8);
AC-015.11 wrong mark → 201; AC-015.12 400 MSG01 / MSG02, 403 MSG08, 409 MSG06 (E10); AC-015.14 / E13 key of no
Project → 403 before triage, E14 bad key → 400, the key from the path only (a body key is ignored), no reason text in
logs.
**Dependencies:** Task 35 (contract file), triage Task 12
**Estimated size:** medium

---

## Task 37: Review feedback and status texts in the panel (Forge)

**Story:** STORY-008
**Feature:** panel-review-feedback-ui
**Description:** `IssuePanel.jsx`: the AC-008.1 text with no link or button; Published + `Scope: …` worded
"Department" / "Whole company" / "This Project only"; the feedback is read for CHANGES_REQUESTED, REJECTED,
NEEDS_UPDATE and UNPUBLISHED; the texts of NEEDS_UPDATE, NEW_VERSION_OPEN, UNPUBLISHED (reason optional); the
fallback texts when the feedback is missing or fails; the Expired text; no form button for any of these. Texts in the
new `panelTexts.js`, message codes in `messages.js`.
**Files:**
- Modify: `forge/src/frontend/panel/IssuePanel.jsx`, `forge/src/frontend/messages.js`
- Create: `forge/src/frontend/panel/panelTexts.js`
- Test: `forge/src/frontend/panel/IssuePanel.test.jsx`, `forge/src/frontend/messages.test.js`
**Tests:** AC-008.1 text only, no button; AC-008.10 each scope; AC-008.12 reason quoted; AC-008.13 new version, and
withdrawn with and without reason; AC-008.14 Expired; AC-008.15 / E11 feedback fails or is null → fallback, no error;
AC-008.7 and AC-008.9 still shown (regression); no form button in Needs update, Unpublished, Expired.
**Dependencies:** Task 35, ticket-review Task 31
**Estimated size:** small

---

## Task 38: The Issue Assist part in the panel (Forge)

**Story:** STORY-015
**Feature:** panel-issue-assist-ui
**Description:** New `IssueAssistPart.jsx` under the status part (design "Forge"): outcome words, Resolver, "Open in
T-Solve"; the suggested Solution with `{n}%`, its non-empty sections in order and the Needs update warning; the open
duplicate with its key opening the issue, "Confirm duplicate" / "Not a duplicate" for a Resolver member; "Mark as
wrong" with the reasons and a text box for OTHER. `tsolveClient.js` gains `confirmDuplicate`, `dismissDuplicate`,
`markSuggestionWrong`, and an error answer exposes `status` and `code`. After an action the part updates in place
(AC-015.7, 015.8, 015.11) and shows the server's message on a refusal, keeping the controls (AC-015.9, 015.12).
**Files:**
- Create: `forge/src/frontend/panel/IssueAssistPart.jsx`, `forge/src/frontend/panel/IssueAssistPart.test.jsx`
- Modify: `forge/src/frontend/panel/IssuePanel.jsx`, `forge/src/frontend/panel/panelTexts.js`, `forge/src/frontend/api/tsolveClient.js`, `forge/src/frontend/api/tsolveClient.test.js`
**Tests:** AC-015.1 to AC-015.13 one test each in `IssueAssistPart.test.jsx` (E3 MSG06 in place of the part, E5
warning, E7 409 keeps buttons, E9 501 code points → MSG02 and no call); client tests for the three calls' paths,
methods and bodies; AC-015.13 no part when `issueAssist` is null.
**Dependencies:** Task 35, Task 36
**Estimated size:** medium

---

## Task 39: Retire the T-Solve account page (Forge)

**Story:** STORY-008
**Feature:** retire-account-page
**Description:** Remove `jira:globalPage` `tsolve-account-settings` and the resource `account-settings` from
`manifest.yml`, the folder `src/frontend/accountSettings/`, `getAccountLink` / `linkAccount` from the client and the
panel's import of `settingsPagePath` (AC-008.1, AC-008.16; the account-link story was retired by KAN-500). Stage only these hunks of
`manifest.yml` (E16: the developer's local `baseUrl` and doubled scope line stay uncommitted). `forge deploy` to the
development environment and check the Apps menu no longer lists "T-Solve account" (E17).
**Files:**
- Modify: `forge/manifest.yml`, `forge/src/manifest.test.js`, `forge/src/frontend/api/tsolveClient.js`, `forge/src/frontend/api/tsolveClient.test.js`, `forge/src/frontend/panel/IssuePanel.jsx`
- Delete: `forge/src/frontend/accountSettings/**`
**Tests:** `manifest.test.js`: no `jira:globalPage`, no `account-settings` resource, the scopes of AC-013.2 unchanged;
the client has no `account-link` call; AC-008.1 panel test (Task 37) has no link.
**Dependencies:** none
**Estimated size:** small
