---
module: jira-app
date: 2026-12-14
iteration: 3
---

# Design: jira-app — iteration 3 (KAN-554 part 1: what the AI told the Reporter, review feedback)

Master: artifacts/04-plans/jira-app/design.md
Spec: artifacts/03-modules/jira-app/spec.md (approved 14/12, version 54d1e889) · Tasks: `iteration-3/tasks.md`
Iteration 2: `iteration-2/design.md` — the panel, `JiraIssueAccess`, `ReviewJiraAccess` and the Forge client are used here.

Scope: KAN-554 part 1 — STORY-015 as approved (AC-015.1–015.4, 015.13–015.19: the AI reply line, its source, "Asked
T-Solve first" and the conversation log), STORY-010 AC-010.3 and AC-010.20–010.22 (the conversation id and the link
from Jira's Create dialog), the STORY-008 changes of KAN-500 (AC-008.1, 008.10, 008.12–008.16) and retiring the Forge
side of STORY-014. Out of scope: parts 2 (Possible duplicate) and 3 (Reporter's answer, Mark as wrong, status label),
each specified when it starts; AC-004.11–004.15, AC-005.11, AC-005.13 (other KAN issues).

## Decisions (user, 14/12)

| # | Question | Decided |
|---|----------|---------|
| P1 | Triage `IssueAssistPanel` and the review feedback member codes are not built | Built in KAN-554 as tasks of those modules (triage Task 12, ticket-review Task 31); their owners review them |
| P2 | Forge "T-Solve account" page still in the app | Removed in KAN-554 (Task 41) |
| P3 | What the panel shows of the AI reply | A line `AI replied · {time}` with "View comment", and the source with its Confidence; the reply text is read in the Jira comment itself (as Intercom and Zendesk keep the AI's answer in the conversation) |
| P4 | Issue created from Ask T-Solve | `Asked T-Solve first` + "View conversation log" opening a Jira modal |
| P5 | How the conversation is tied to the issue | From Jira's Create dialog: the spike of 14/12 showed `onClose` returns `{payload: [{issueId}]}` for Create, `[]` for Cancel and several ids for "Create another"; the page sends them with its conversation id; no asker account is stored |
| P6 | One conversation, several issues | Linked to all of them (a link table, not the single `chatbot_answer.jira_issue_key`) |
| P7 | Forge remote | `operations: [storage, compute]` and `storage.inScopeEUD: true` — `compute` is required for `invokeRemote` (BUG, Task 41 note) |

### Decided in planning

- **The source Solution is the result's best Ticket** (`suggestion_result.best_ticket_id`, triage T1). Not openable →
  only the Confidence (AC-015.4).
- **"View comment"** opens `/browse/{key}?focusedCommentId={id}` with `router.open`; the id is
  `suggestion_result.jira_comment_id` (stored by the tracker when it posts).
- **`AI replied` needs both** the COMMENTED event time and the comment id; either missing → no reply line.
- **"Open in T-Solve" URL is built on the server**: the Workspace origin as `notification` builds it
  (`NotificationEmailRenderer.siteOrigin(template, workspace.siteName())`) + `IssueAssistPanel.detailPath(issueKey)`;
  no origin → no link.
- **Asked first** = the issue's labels contain `tsolve-asked`, read from the stored `suggestion_result`
  (`asked_before`, tracker AC-011.8 / KAN-543) — not from the Forge client.
- **Link table** `ask_conversation_issue (conversation_id UUID, jira_issue_key, linked_at, PK both)` in the tenant
  database; `chatbot_answer` gains `conversation_id UUID NULL` (index). Owned by the chatbot module (change asked);
  written by jira-app through a chatbot port `AskConversationLinks` (`link(conversationId, projectId, issueKey)`,
  `answersOf(issueKey)`).
- **The link checks** (AC-010.21) read the issue with the app token (`tracker` `TicketTrackerClient`, the Workspace's
  connected account): `fields=project,reporter`; the issue key comes from Jira, never from the client.
- **Conversation id is generated in the page** with `crypto.randomUUID()` once per page open (`useRef`).

## Architecture Overview

```
Forge jira:issuePanel (IssuePanel.jsx)
  ├─ GET /jira-app/issues/{key}/panel ─► JiraAppSolutionServiceImpl.panel
  │                                       ├─ JiraIssueAccess.inIssue (FIT → linked Account, Project, member)
  │                                       ├─ SolutionFormTicketService.findPanelTicket → status + Solution scope   AC-008.10
  │                                       └─ member only: IssueAssistPanelReader ─────────────────────────────────  STORY-015
  │                                             ├─ triage IssueAssistPanel.detail(issueKey, accountId)
  │                                             │     (COMMENTED time, comment id, best Ticket id, confidence, askedFirst)
  │                                             ├─ SuggestedSolutionReader.openable(accountId, bestTicketId)      AC-015.2–015.4
  │                                             ├─ AskConversationLinks.exists(issueKey) → hasAskLog                AC-015.15
  │                                             └─ Workspace origin + detailPath → detailUrl                         AC-015.1
  │                                          (any exception in the reader → issueAssist.unavailable, AC-015.13)
  ├─ GET /jira-app/issues/{key}/ask-log ─► member check ─► AskConversationLinks.answersOf(key)          AC-015.16–015.18
  └─ GET /jira-app/issues/{key}/review-feedback (ticket-review; member codes NEEDS_UPDATE, NEW_VERSION_OPEN, UNPUBLISHED)

Forge jira:projectPage (AskTsolvePage.jsx)
  ├─ POST /jira-app/questions {question, history, conversationId} ─► chatbot stores answer + conversation_id  AC-010.3
  └─ CreateIssueModal.onClose({payload:[{issueId}…]})
        └─ POST /jira-app/questions/conversations/{conversationId}/issues {issueIds}                       AC-010.20
              └─ per id: read issue as app → project = FIT project, reporter = FIT principal,
                 conversation has answers of that site+project → link (once)                                AC-010.21
```

- **Logs**: ids, issue keys, outcome codes, HTTP status, exception class; never a question, an answer, Solution text
  or a Jira account (AC-015.14).
- **Plain text**: every text goes out as a JSON string and is shown with UI Kit `Text` (AC-015.19).

## Interfaces

### triage `IssueAssistPanel` (triage STORY-012; part 1 needs `detail` and `detailPath` only)

`Optional<PanelDetail> detail(String issueKey, UUID accountId)` — empty when the Account may not see the issue or it has
no result (AC-009.5). `PanelDetail(Instant commentedAt, String commentId, BigDecimal confidence, UUID bestTicketId,
boolean askedFirst)`; `bestTicketId` only when `SourceTicketAccess.openable` lists it. `String detailPath(issueKey)` →
`/issue-assist/` + path-encoded key. The duplicate and wrong-mark methods come with parts 2 and 3.

### jira-app

| Type | Shape |
|------|-------|
| `IssuePanelResponse` | + `String solutionScope` (only with PUBLISHED) and `IssueAssistPart issueAssist` (null when AC-015.13 applies) |
| `IssueAssistPart` | `boolean unavailable`, `String detailUrl`, `AiReply reply` (null without an AI reply), `boolean askedFirst`, `boolean hasAskLog` |
| `AiReply` | `Instant commentedAt`, `String commentId`, `int confidence` (whole percent, half up), `SourceSolution source` (null when not openable) |
| `SourceSolution` | `UUID id`, `String title`, `String ticketUrl`, `boolean needsUpdate` |
| `AskLogEntry` | `String question`, `Instant askedAt`, `String outcome`, `String answerText`, `List<Citation> sources` (labels as AC-010.6) |
| `ConversationIssuesRequest` | `{ issueIds: string[] }` (1–20 ids, digits only) |

OpenAPI (`frontend/openapi/tsolve-api.yaml`, before code): `IssuePanel` gains the fields; new
`getIssueAskLog` (`GET /api/v1/jira-app/issues/{issueKey}/ask-log`) and `linkAskConversationIssues`
(`POST /api/v1/jira-app/questions/conversations/{conversationId}/issues`); `JiraAppQuestionRequest` gains
`conversationId` (UUID, required); the review-feedback `code` enum gains three codes (ticket-review Task 31).

## Forge

| File | Change |
|------|--------|
| `src/frontend/panel/IssuePanel.jsx` | AC-008.1 text; feedback read for four statuses; STORY-008 texts; renders `<IssueAssistPart>` |
| `src/frontend/panel/panelTexts.js` (new) | The short Jira App texts of STORY-008 and STORY-015 |
| `src/frontend/panel/IssueAssistPart.jsx` (new) | `AI replied · {time}` + "View comment"; `Source {title} · {n}%` + "May be outdated" / `Restricted source · {n}%`; `Asked T-Solve first` + "View conversation log"; "Open in T-Solve"; MSG06 when unavailable |
| `src/frontend/panel/AskLogModal.jsx` (new) | Modal "Conversation log": each question with its time, the answer or the outcome message, sources; MSG06 on failure |
| `src/frontend/askTsolve/AskTsolvePage.jsx` | `conversationId` per page open, sent with each question; `onClose` → `linkConversationIssues` when connected and ids exist; the "nothing comes back" comment updated |
| `src/frontend/api/tsolveClient.js` | − `getAccountLink`, `linkAccount`; + `getAskLog`, `linkConversationIssues`; `askQuestion` sends `conversationId` |
| `manifest.yml` | remote `operations` + `storage.inScopeEUD`; − `jira:globalPage` and `account-settings` |

## Edge Cases & Risks

| # | Case | Handling | Test |
|---|------|----------|------|
| E1 | Linked non-member opens the panel | Status part only; `issueAssist` null | T35 |
| E2 | Member, no `suggestion_result` | `issueAssist` null | T35 |
| E3 | Reading triage, the ticket or the links throws | `unavailable`; Forge shows MSG06 in place of the part | T35, T38 |
| E4 | Best Ticket not openable (other Project's PROJECT scope, Unpublished) | `source` null → `Restricted source · {n}%` | T35, T38 |
| E5 | Comment posted but COMMENTED event missing (or the reverse) | No reply line | T35 |
| E6 | `onClose` never called (Atlassian bug) or link call fails | Nothing shown; `Asked T-Solve first` without link | T39, T40 |
| E7 | Client sends an issue id of another project, or one reported by someone else | Skipped, 204 | T36 |
| E8 | Client sends an unknown conversation id, or one of another site/project | Nothing linked, 204 | T36 |
| E9 | The same ids sent twice (double close, retry) | Linked once (PK) | T36 |
| E10 | "Create another": 2+ ids | All linked; each issue shows the same log | T36, T39 |
| E11 | More than 20 ids, a non-numeric id | 400 MSG06, nothing linked | T36 |
| E12 | Non-member calls `…/ask-log` | 403 MSG08 | T36 |
| E13 | Conversation in a Jira project not connected to T-Solve | The page links nothing (`connected` false) | T39 |
| E14 | Jira unreachable while checking an id | That id skipped, logged by key and status; 204 | T36 |
| E15 | `manifest.yml` holds the developer's local `baseUrl` | Commit only the `operations`/`storage` and module hunks | T41 |
| E16 | `operations` change is a major upgrade | Each site's admin re-consents; production site `t-solve.atlassian.net` too | T41 |

## Change 2026-12-16: Finish respects the issue's security level (BUG-495, KAN-537)

Spec: AC-004.16 to AC-004.18, AC-012.8. The reader `IssueSecurityLevels` and the scope in `SolutionFormSubmission` come
from ticket-repository Task 42.

- **Where.** `JiraAppSolutionServiceImpl.submit`, after `requireMember()` (a non-member causes no Jira call) and before
  `tickets.submit` / `tickets.resubmit`. That service is deliberately not `@Transactional`, so the Jira call holds no
  database connection of a ticket transaction (AC-004.18).
- **Rule.** `hasSecurityLevel(issueKey)`: false → DEPARTMENT; true or empty → PROJECT. One expression for a first
  submission and a resubmission; "never widen" is enforced by the ticket `UPDATE`, not here.
  Chosen: the server reads Jira. Alternative: Forge sends the `security` field with the request — rejected, because the
  scope would then depend on the client (D56).
- **Contract and Forge.** No change: the request and the response keep their shape, and the panel already shows
  `Scope: This Project only.` once the ticket is Published (AC-008.10).
- **Time.** At most 5 s more at Finish (2 s connect + 3 s read), within the 20 s of Non-Functional 2. The checks of
  AC-004.11 and AC-004.12 run before the submission, in their own job (change 2026-12-25).

| # | Case | Handling | Task |
|---|------|----------|------|
| E17 | Jira down, slow, or the service account may not see the issue | Scope PROJECT, warning log with the key and the error type, MSG66 as usual | T42 |
| E18 | The Jira App retries Finish after a 5xx (AC-004.4) | The level is read again; the ticket is still created once (MSG31) | T42 |
| E19 | The request carries a scope or a security level | Ignored: `SubmitSolutionRequest` has no such field | T42 |

## Change 2026-12-24: no Draft when T-Solve closed the issue itself (AC-005.13, KAN-567)

Spec: AC-005.13 (approved). Reader: tracker `IssueOutcomes` (AC-021.6), already a dependency of jira-app.

- **Where.** `IssueUpdatedServiceImpl.receive`, only on a move into Done, before the Draft owner is looked up. When the
  issue was closed by T-Solve the Done state is recorded as today with no Draft owner, so no Draft is created, no AI
  draft starts and no reminder follows; the tracker is still told (TR3).
- **Rule.** Closed by T-Solve = `IssueOutcomes.of(key)` has the outcome `SOLVED_AUTOMATICALLY` or `CLOSED_NO_RESPONSE`,
  else `IssueOutcomes.timeline(key)` has a `DUPLICATE_LINKED` entry. The timeline is read only when the outcome does
  not decide it.
- **Read failure (user, 24/12).** A failed read counts as "not closed by T-Solve": the Draft is created as before and a
  warning names the issue key and the error type. Same reasoning as `wasDone`: a missing Draft costs the Resolver's
  work, an extra one only a reminder. The webhook is never failed by this read.
- **Race with the tracker's own close (user, 24/12).** The tracker moves the issue to Done in Jira before it stores the
  outcome (`IssueAnswerServiceImpl.close`, `CountdownCloseStep`). It does so with the Jira App's own token
  (`WorkspaceJiraServiceAccount`), and the `avi:jira:updated:issue` trigger has `filter.ignoreSelf: true`, so that
  move sends no event to this endpoint. The check therefore covers a person's move into Done (the duplicate case) and
  is a second guard otherwise. Chosen: read at the webhook only (option B). Rejected: removing the Draft on the
  tracker's `IssueClosedEvent` (A) and a "closing" mark in the tracker before the transition (C), both for a race
  `ignoreSelf` already prevents. To check in system test: answer Solved on an assigned issue → no Draft.

| # | Case | Handling | Task |
|---|------|----------|------|
| E20 | Outcome SOLVED_AUTOMATICALLY or CLOSED_NO_RESPONSE, then a person moves the issue into Done | No Draft, Done state recorded | T44 |
| E21 | Duplicate linked by T-Solve, then a person moves the issue into Done | No Draft, Done state recorded | T44 |
| E22 | Closed by T-Solve, reopened (outcome REOPENED), then moved into Done again | Draft as AC-005.7 | T44 |
| E23 | `IssueOutcomes` throws | Draft as AC-005.7, warning log, webhook answered | T44 |

## Change 2026-12-25: the checks on Finish (BUG-629, KAN-558)

Spec: AC-004.11 to AC-004.15, AC-004.19 to AC-004.21.

- **Where.** `SolutionCheckService` and `JiraAppSolutionCheckController`; the Forge form calls `checkSolution`, then
  submits, or shows what was found (steps "checks" and "existing" of `SolutionFormModal`).
- **Job, not one call.** A scan may wait 60 s for the AI and a Forge call ends after 20 s, so the checks reuse the job
  store and polling of the rewrite. Rejected: running them inside the submission (a timeout would hide a created
  ticket) and a 15 s limit (a slow AI would let a password through without a warning).
- **Two tasks per job** on their own pool (`JIRA_APP_CHECK_THREADS`, 8): each has its own limit, and one failing keeps
  the other's answer. The similarity search runs in the issue's Workspace scope, outside a transaction.
- **`merge.canUse`** (contract): a Project Manager may write a Solution but is no Resolver member, so only a Resolver
  gets "Solved with this Solution"; `solution-use` checks it again.
- **Order in `solution-use`.** The use is recorded before the Draft is deleted, so a refusal changes nothing
  (AC-004.15); the record replaces itself, so a retry is harmless.

| # | Case | Handling |
|---|------|----------|
| E24 | AI down | Pattern findings still shown, with "AI could not check this text" |
| E25 | Pool full, Redis down, job lost, 75 s passed | Finish submits (AC-004.20) |
| E26 | Close during the checks | The checks stop, the Draft is kept, nothing is submitted |
| E27 | The Solution was withdrawn after the form opened | 409 MSG06, the form stays open |
