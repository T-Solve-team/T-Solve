---
module: jira-app
date: 2026-12-14
iteration: 3
---

# Design: jira-app — iteration 3 (KAN-554: Issue Panel shows the Possible duplicate, what T-Solve did, review feedback)

Master: artifacts/04-plans/jira-app/design.md
Spec: artifacts/03-modules/jira-app/spec.md (approved; Changelog rows 2026-12-06 and 2026-12-08) · Tasks: `iteration-3/tasks.md`
Iteration 2: `iteration-2/design.md` — the panel, `JiraIssueAccess`, `ReviewJiraAccess` and the Forge client are used here.

Scope: STORY-015 (the Issue Assist part of the panel and its three actions) and the STORY-008 changes of KAN-500 —
AC-008.1 (unmatched text, no link), AC-008.10 (Published with its scope), AC-008.12 to AC-008.15 (Needs update,
Unpublished, Expired, the fallback) and AC-008.16 (the user only through identity's link) — plus retiring the Forge
side of STORY-014. Backend and Forge. Two pieces owned by other modules are built here too (user, 14/12): triage
`IssueAssistPanel` (triage STORY-012, triage Task 12) and the member codes of the review feedback endpoint
(ticket-review AC-009.13, ticket-review Task 31); their owners (Trần Hải Anh, Phạm Tùng Dương) review those commits.
Out of scope: Finish with merge suggestion, scan and "Solved with an existing Solution" (AC-004.11–004.15), no Draft
when T-Solve closed the issue (AC-005.13) and `draftOnResolve` (AC-005.11) — other KAN issues.

## Decisions (user, 14/12)

| # | Question | Decided |
|---|----------|---------|
| P1 | Triage `IssueAssistPanel` and the `NEEDS_UPDATE` / `NEW_VERSION_OPEN` / `UNPUBLISHED` feedback are not built | Built in KAN-554 against the triage and ticket-review specs (triage AC-012.1–012.3, ticket-review AC-009.13), as tasks of those modules; the owners review them |
| P2 | The Forge "T-Solve account" page (`jira:globalPage`, `accountSettings/`, the `account-link` client) is still in the app although the backend endpoints are gone | Removed in KAN-554 (Task 39) |

### Decided in planning (builder check, inline)

- **The suggested Solution is the result's best Ticket** (`suggestion_result.best_ticket_id`, the Ticket that gave the
  Confidence, triage T1). The panel never falls back to the next source: AC-015.4 hides it when the viewer may not open
  it. Its sections are read from the `ticket` row of that public id; the text in `suggestion_result.suggested_solution`
  (the Automatic comment text) is not shown in the panel.
- **The outcome words are the spec's** (STORY-015 Terms: "Waiting for the Reporter", "Solved automatically", "Closed
  for no response", "Handed to a person", "Reopened", "No suggestion"). The web screen's `OUTCOME_LABELS` differ
  ("Solved", "Closed, no response", "Handed to a Resolver"); the spec says they are the same words — reported to the
  user, the panel follows the spec until it changes.
- **"Open in T-Solve" URL is built on the server**: the Workspace origin as `notification` builds it
  (`NotificationEmailRenderer.siteOrigin(template, workspace.siteName())`) + `IssueAssistPanel.detailPath(issueKey)`.
  No origin (no catalog entry) → `detailUrl` null and the panel shows no link.
- **Wrong-mark reasons come from the server** (`issueAssist.wrongReasons`, from `IssueAssistPanel.wrongReasons()`, in
  the order NOT_RELEVANT, OUTDATED, INCORRECT, OTHER); the Forge app words them as the web does ("Not relevant",
  "Outdated", "Incorrect", "Other").
- **A decided duplicate is refused with 409 MSG06** by `IssueAssistPanel` (`duplicate_decision` not null), because
  the tracker's `confirmDuplicate` returns quietly for an already confirmed one and AC-015.9 asks for 409.
- **The panel's Solution scope** comes with the status in one read: `SolutionFormTicketService.findPanelTicket(issueKey)`
  → `(status, solutionScope)` of the issue's ticket (replaces `findStatus` in the panel only).
- **Member feedback is read for every member** — the panel calls `review-feedback` when the status is
  CHANGES_REQUESTED, REJECTED, NEEDS_UPDATE or UNPUBLISHED (was: the first two only).

## Architecture Overview

```
Forge jira:issuePanel (IssuePanel.jsx)
  ├─ GET  /jira-app/issues/{key}/panel ──► JiraAppPanelController ─► JiraAppSolutionServiceImpl.panel
  │                                          ├─ JiraIssueAccess.inIssue (FIT → linked Account via JiraAccountLinkLookup, Project, member)
  │                                          ├─ SolutionFormTicketService.findPanelTicket → status + solutionScope     AC-008.10
  │                                          └─ member only: IssueAssistPanelReader (jiraapp) ──────────────────────  STORY-015
  │                                                ├─ triage IssueAssistPanel.detail(issueKey, accountId)            triage AC-012.1
  │                                                ├─ SuggestedSolutionReader.openable(accountId, bestTicketId)       AC-015.2–015.4
  │                                                └─ WorkspaceOrigin + detailPath → detailUrl                         AC-015.1
  │                                             (a RuntimeException from the reader → issueAssist.unavailable = true, AC-015.13)
  ├─ GET  /jira-app/issues/{key}/review-feedback ─► JiraReviewFeedbackController (ticket-review)
  │        writer: MSG64 / REJECTED (unchanged) · member: NEEDS_UPDATE / NEW_VERSION_OPEN / UNPUBLISHED    ticket-review AC-009.13
  ├─ POST /jira-app/issues/{key}/duplicate/confirm  ─┐
  ├─ POST /jira-app/issues/{key}/duplicate/dismiss  ─┼► JiraAppIssueAssistController ─► IssueAssistPanel (triage)
  └─ POST /jira-app/issues/{key}/suggestion/wrong-marks ┘      confirm/dismiss → IssueAssistService checks → tracker IssueAssistActions
                                                               markWrong → WrongMarkService.mark
```

- **One gate for every call**: `JiraIssueAccess.inIssue` already resolves the Workspace from the verified FIT site,
  the user through `JiraAccountLinkLookup` (AC-008.16) and the Project by the issue's project key; a key of no Project
  → 403 MSG08 (AC-015.14). The new endpoints use it the same way.
- **Triage decides, jira-app only maps**: `IssueAssistPanel` applies the web checks (AC-009.5, 009.7, 009.8, 008.1,
  008.4–008.6) and throws `IssueAssistRefusedException(status, code)`; jira-app's exception handler answers that status
  with `{code}`. A tracker failure (`IssueAssistActionException`) becomes `IssueAssistRefusedException(502, MSG06)`.
- **The Issue Assist part never breaks the panel**: the reader runs after the status part; any exception there is
  logged (issue key + exception class) and turned into `issueAssist: {unavailable: true}`.
- **Logs**: ids, issue keys, outcome codes, HTTP status, exception class. Never Solution text, a wrong-mark reason
  text or a name (NF 3, AC-015.14).

## Interfaces

### triage `IssueAssistPanel` (`vn.tsolve.triage.service`, triage STORY-012)

| Method | Returns / does |
|--------|----------------|
| `Optional<PanelDetail> detail(String issueKey, UUID accountId)` | Empty when the Account may not see the issue or it has no result (AC-009.5). `PanelDetail(outcome, resolverName, confidence, bestTicketId, duplicateKey, duplicateOpen, markedWrong, resolver)`: `bestTicketId` only when `SourceTicketAccess.openable` lists it for the Account; `duplicateOpen` = key present and `duplicate_decision` null; `markedWrong` = a `suggestion_wrong_mark` row by the Account; `resolver` = `ProjectRoles.isResolver(account, project)` |
| `void confirmDuplicate(String issueKey, UUID accountId)` / `dismissDuplicate(…)` | Not a Resolver → 403 MSG08; no open duplicate (none, or decided) → 409 MSG06; then `IssueAssistActions`; tracker failure → 502 MSG06 |
| `void markWrong(String issueKey, UUID accountId, String reason, String text)` | `WrongMarkService.mark` with its checks; its exceptions → `IssueAssistRefusedException` with their status and code (400 MSG01/MSG02, 403 MSG08, 404 MSG04, 409 MSG06); the jira-app endpoint answers a 404 refusal as 409 MSG06 (the Exposed table lists no 404) |
| `List<String> wrongReasons()` | `NOT_RELEVANT, OUTDATED, INCORRECT, OTHER` |
| `String detailPath(String issueKey)` | `/issue-assist/` + the path-encoded key (AC-012.3) |

Built as `IssueAssistPanelImpl` reusing `IssueAssistServiceImpl`'s visibility and summary code (extract a
package-private method that takes a `TSolveUser`; the Account comes from `AccountDirectory.findActive(accountId)` —
none → empty / 403).

### jira-app

| Type | Shape |
|------|-------|
| `IssuePanelResponse` | + `String solutionScope` (`DEPARTMENT`, `COMPANY`, `PROJECT`; only with PUBLISHED, else null) and `IssueAssistPart issueAssist` (null when AC-015.13 applies) |
| `IssueAssistPart` | `boolean unavailable`, `String outcome`, `String resolverName`, `String detailUrl`, `SuggestedSolution suggestedSolution` (null when none or not openable), `String duplicateKey` (only while open), `boolean resolverMember`, `boolean markedWrong`, `List<String> wrongReasons` |
| `SuggestedSolution` | `UUID id`, `String title`, `int confidence` (whole percent, `confidence × 100` rounded half up), `String status` (`PUBLISHED` or `NEEDS_UPDATE`), `SolutionSections sections` |
| `SuggestedSolutionReader` (port, `jiraapp.service`) | `Optional<SuggestedSolution…> openable(UUID accountId, UUID ticketPublicId)` — the ticket row, `TicketOpenAccess.mayOpen`, status PUBLISHED or NEEDS_UPDATE only |
| `WrongMarkBody` | `{ reason, text }` → 201 |

OpenAPI (`frontend/openapi/tsolve-api.yaml`, before code): `IssuePanel` gains the two fields and the
`IssueAssistPart` / `SuggestedSolution` schemas; three new operations `confirmIssueDuplicate`,
`dismissIssueDuplicate`, `markIssueSuggestionWrong` (tag `jira-app`, `forgeInvocationToken`); the review feedback
`code` enum gains `NEEDS_UPDATE`, `NEW_VERSION_OPEN`, `UNPUBLISHED`.

### ticket-review `review-feedback` (ticket-review AC-009.13)

`ReviewJiraAccess` gains `inMemberIssue(caller, issueKey, member -> …)` (the jira-app adapter
`JiraIssueAccessReviewAdapter` implements it with `JiraIssueAccess`). The controller keeps the writer branch first;
when it returns nothing, for a member it reads the issue's ticket: NEEDS_UPDATE → its latest NEEDS_UPDATE decision's
text as `reason` (blank → no feedback); UNPUBLISHED with an open new version (D49) → `NEW_VERSION_OPEN`; UNPUBLISHED
otherwise → `UNPUBLISHED` with `manager_name` (the Unpublish decision's actor's full name; blank → no feedback) and
`reason` (null when none).

## Forge

| File | Change |
|------|--------|
| `src/frontend/panel/IssuePanel.jsx` | AC-008.1 text instead of MSG62 + link; feedback read for the four statuses; texts of AC-008.10, 008.12–008.15; renders `<IssueAssistPart>` below the status part for `panel.issueAssist` |
| `src/frontend/panel/panelTexts.js` (new) | The Jira App texts of STORY-008 and STORY-015 and the outcome / reason words, one place |
| `src/frontend/panel/IssueAssistPart.jsx` (new) | Outcome words, Resolver, "Open in T-Solve" (`router.open(detailUrl)`), suggested Solution (title, `{n}%`, sections in order, Needs update warning), `Possible duplicate of {key} (open)` (key → `router.open('/browse/' + key)`), the two buttons, "Mark as wrong" → reasons (`Select`) + `TextArea` for OTHER (MSG01 empty, MSG02 > 500) |
| `src/frontend/api/tsolveClient.js` | − `getAccountLink`, `linkAccount`; + `confirmDuplicate`, `dismissDuplicate`, `markSuggestionWrong`; an error answer carries its `status` and `code` so the panel shows that message |
| `src/frontend/messages.js` | + `NEEDS_UPDATE`, `NEW_VERSION_OPEN`, `UNPUBLISHED` (params as in AC-008.12, 008.13) |
| `manifest.yml`, `src/frontend/accountSettings/**`, `src/manifest.test.js` | − `jira:globalPage` and resource `account-settings`; folder deleted |

Panel texts (spec): "Your Jira account is not matched to a T-Solve account. Ask your T-Solve Admin if you need
access." · "Solution approved and published." + ` Scope: {Department | Whole company | This Project only}.` ·
`This Solution may be outdated or wrong: "{reason}".` / "This Solution may be outdated or wrong." · "A new version of
this Solution is being written." · `Withdrawn by {manager_name}.` [+ ` "{reason}"`] / "Solution withdrawn." · "Review
overdue. A Project Manager can send it back to review." · "This Solution may be outdated or wrong" (warning above the
suggestion) · `Possible duplicate of {issue_key} (open)` · `Linked as a duplicate of {issue_key}.` · flag "Marked as
not a duplicate" · "Marked as wrong" · "Open in T-Solve" · "Confirm duplicate" · "Not a duplicate" · "Mark as wrong".

## Edge Cases & Risks

| # | Case | Handling | Test |
|---|------|----------|------|
| E1 | Linked user who is not a member opens the panel | Status part as today; `issueAssist` null (AC-015.13) | T35 |
| E2 | Member, issue without `suggestion_result` (created before Issue Assist) | `detail` empty → `issueAssist` null | T35, T12 |
| E3 | Reading triage or the ticket throws | `issueAssist.unavailable` true, status part still shown; Forge shows MSG06 in place of the part | T35, T38 |
| E4 | Best Ticket not openable (scope PROJECT of another Project, Unpublished, Expired) | `suggestedSolution` null, no title or id in the JSON; "Mark as wrong" hidden (it needs a shown suggestion, AC-015.10) | T12, T35 |
| E5 | Best Ticket in Needs update | Shown with the warning (AC-015.3) | T35, T38 |
| E6 | Two Resolvers click Confirm at once | Second sees 409 MSG06 (decided) or the tracker's no-op; panel keeps working | T12, T36 |
| E7 | Duplicate decided on the web while the panel is open | Click → 409 MSG06 shown, buttons kept (AC-015.9); reload on `JIRA_ISSUE_CHANGED` | T36, T38 |
| E8 | Jira refuses or is down during confirm | 502 MSG06, nothing changed in triage; the tracker records DUPLICATE_ACTION_FAILED | T12, T36 |
| E9 | OTHER with 501 characters, or emoji counted as code points | Forge counts code points like the server (`[...text].length`); MSG02 | T38, T36 |
| E10 | Wrong mark twice (another tab) | 409 MSG06 from `WrongMarkService` | T36 |
| E11 | Needs update decision with no reason / Unpublish actor without a name | No feedback → fallback text of AC-008.15 | T31, T37 |
| E12 | Unpublished with an open new version written by someone else | Member sees "A new version of this Solution is being written." | T31 |
| E13 | Issue key of a Jira project that is no Project, on the new POSTs | 403 MSG08 before triage is called | T36 |
| E14 | Path key `abc-1`, too long, or with `/` | 400 by the existing `ISSUE_KEY` pattern | T36 |
| E15 | `detailUrl` origin unknown (catalog lookup fails) | Link hidden, rest shown | T35 |
| E16 | `manifest.yml` holds the developer's local `baseUrl` and a doubled scope line (uncommitted) | Task 39 stages only its own hunks; never commits `baseUrl` | T39 |
| E17 | Forge app version still has the global page until redeploy | Retiring it needs `forge deploy` + the dev-site check; no backend change depends on it | T39 |
