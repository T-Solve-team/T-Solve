---
type: review-note
date: 2026-12-07
status: applied
source: cross-check of the Issue Assist redesign specs on main at 02cad59a
brief: artifacts/02-discovery/issue-assist-redesign.md
handoff: artifacts/02-discovery/issue-assist-spec-handoff.md
---

# Issue Assist redesign: conflicts between module specs, and proposed fixes

For the PO. Handoff section 6 rule 2: shared changes are applied by the PO, not by a work package. Each fix below is
a **recommendation**; where a PO decision is needed the alternative is given.

**What was checked:** the brief, the handoff, the "Required from other modules" section of the 18 module specs
changed since KAN-499, and each named port, notification type, threshold and default against its provider's spec.
Not every acceptance criterion of the ~4,100-line diff was compared line by line.

New acceptance criteria below are written "new AC" without a number: the module owner gives the next free id
(handoff rule 4: never reuse a removed id).

## A. Conflicts (two specs, or a spec and the brief, say different things)

| # | Conflict | Where | Effect if built as written |
|---|----------|-------|----------------------------|
| A1 | Review emails sent twice | ticket-review STORY-010 (AC-010.1, AC-010.8: queues the Reject / Request Changes email itself, button to the Jira issue) vs notification N3 and its catalogue (SOLUTION_REJECTED, SOLUTION_CHANGES_REQUESTED, email "yes", link to `/tickets/<uuid>`) | The author gets two emails with two different links |
| A2 | Needs update in the Chatbot | chatbot STORY-019 (AC-019.1–019.6: `SolutionRetrieval.nearest` returns `NEEDS_UPDATE` with `status`) vs search AC-010.3 (leaves out every ticket not `PUBLISHED`) and search Out of Scope ("until then `nearest` returns Published Solutions only") | Chatbot STORY-019 can never fire; the brief says Needs update is shown with a warning in the Chatbot |
| A3 | Review deadline unit | Brief (counted in Working hours); workspace lists ticket-review as a `WorkingHours` consumer for it; notification N4 ("N working days"); project-integration keeps `reviewRange` in calendar days; ticket-review uses calendar days in Vietnam time | Three readings of one deadline |
| A4 | Suggestion accuracy by threshold (brief story 22) has no screen | triage line 47 ("Project Detail shows the suggestion accuracy") vs project-integration P14 (not in Project Detail) vs dashboard-audit line 315 (not on this page) | triage's API exists, no screen shows it |
| A5 | Issues labelled `tsolve-asked` skip duplicate detection | Brief ("Duplicate detection runs for every new Issue") vs tracker AC-003.1, AC-011.8 (no suggestion result for `tsolve-asked`); jira-app AC-015.13 follows tracker | No Possible duplicate, no Knowledge gap signal, not counted in Dashboard coverage for those Issues |
| A6 | AI draft on resolve, merge suggestion and sensitive-data scan have no caller | ai "Required from other modules" (jira-app calls `draftOnResolve` in the Done job, `mergeCandidate` and `scan` from the Solution Form) vs jira-app (WP-01), which names none of them; its `ai` row still says "rewrite only (no AI draft since KAN-371)", against its own AC-005.11 (KAN-474) | Brief stories 30, 32, 33 are built in `ai` but never reach a user |
| A7 | How Needs update notifications are sent | ticket-review D-R7 ("`notification` sends it on the 'tickets need update' event and on assignment") vs notification N1 (no listener; the sender calls `notify`) | Nobody sends SOLUTION_NEEDS_UPDATE or SOLUTION_UPDATE_ASSIGNED |
| A8 | ~~Two sources for the default confidence threshold~~ | project-integration P9 says the default is `SUGGESTION_MIN_SIMILARITY`, the same variable triage reads | **Not a conflict.** Wording only, see fix F8 |
| A9 | "Solved with an existing Solution" (brief stories 30, 31) read two ways | ai (user decision 05/12): only an Issue the Reporter marked Solved; dashboard-audit DA13 (user decision 07/12): a Resolver resolves the Issue with an existing Solution in the Solution form, recorded as `SolutionUses` | No module records a Resolver's use, so Dashboard `resolverUse` stays null and story 31 is half built |

## B. Ports named by a consumer and missing from the provider's spec

| # | Consumer | Needs | Provider |
|---|----------|-------|----------|
| B1 | dashboard-audit (AC-006.6, AC-006.8) | `AssistSettingsHistory(projectId)`. Without it there is no MTTR baseline | project-integration |
| B2 | dashboard-audit (STORY-007) | `TrackerIssueHistory.issues(projectKey, since)` | tracker |
| B3 | dashboard-audit (DA13) | `SolutionUses.forIssues(issueKeys)` | jira-app / ticket-repository |
| B4 | knowledge-gap | `TriageKnowledgeGapEvent` (shape in the knowledge-gap spec) | triage |
| B5 | jira-app (STORY-015) | Java service behind the Issue Assist detail, duplicate actions and wrong mark | triage |
| B6 | project-integration | `JiraSync.requestRun()` and the event `JiraSyncFinished(workspaceId, runId)` | identity |
| B7 | project-integration | `TrackerProjectService.listProjects()` with each project's category id and name | tracker |
| B8 | knowledge-gap | `KnowledgeGapAssignees` | identity |
| B9 | knowledge-gap | `GapLinks` (`solution`, `wikiPage`) | ticket-repository, wiki |
| B10 | jira-app (AC-008.12, AC-008.13) | review-feedback endpoint also returns `NEEDS_UPDATE`, `NEW_VERSION_OPEN`, `UNPUBLISHED` | ticket-review |
| B11 | search (STORY-014) | ticket-review names `TicketFeedbackChangedEvent` and `TicketFeedbackCounts` | ticket-review |
| B12 | knowledge-gap, project-integration | Notification types `KNOWLEDGE_GAP_REOPENED`, `DEFAULT_RESOLVER_CLEARED` | notification |
| B13 | platform-console (AC-003.1) | Email outbox accepts a platform email with no Workspace bound (worker AC-004.2 refuses it) | worker |
| B14 | workspace | platform AC-004.21 uses `MSG61` instead of `MSG156`; AC-001.20 allows the key `workspace_id`; AC-004.23 accepts a repeated link of the same site on the same Workspace | platform |

## C. Minor

| # | Issue |
|---|-------|
| C1 | dashboard-audit fixes its dates and its nightly job in `Asia/Ho_Chi_Minh`; tracker, knowledge-gap and notification take the time zone from `WorkingHours` |

## D. Second pass (07/12, same commit 02cad59a): the changed criteria of all 18 specs read

A1–A9, B1–B14 and C1 above are still true at 02cad59a. New findings:

| # | Conflict | Where | Effect if built as written |
|---|----------|-------|----------------------------|
| D1 | Two rules for who may open a Solution | search Terms "Usable by the user" (DEPARTMENT: its Department; COMPANY: every Ticket Resolver and Project Manager; PROJECT: members of its Project only) vs ticket-repository AC-008.1 (Ticket Detail by `canAccessDepartment` of the ticket's Project only, no scope). search lists it as a "Proposed shared change"; ticket-repository (approved) is unchanged. jira-app AC-015.2/015.4, knowledge-gap `GapLinks.solution`, ticket-repository D53/AC-012.5 and ticket-review D-R6 all point at AC-008.1 | A COMPANY Solution of another Department is listed on Solutions but its Ticket Detail answers 403; a PROJECT Solution (Jira security level) opens in Ticket Detail and the Jira panel for anyone with access to its Department, which leaks restricted knowledge |
| D2 | The Chatbot ignores DEPARTMENT scope | search Terms "Workspace Solution" and chatbot Requirement 2 (every Department, only PROJECT left out; user decision 05/12, WP-04) vs glossary "Solution scope: its Department (the default)" | A DEPARTMENT Solution answers people of every Department in the Chatbot, so COMPANY means nothing there. PO: keep it and reword the glossary, or filter the Chatbot by scope like search |
| D3 | A Project with no Department, or whose Department changes | project-integration P6, P7, AC-015.2, AC-015.3 (`project.department_id` nullable, decided again after every Jira sync) vs search "Searchable ticket" (Project's Department `ACTIVE`), triage T2, ticket-repository AC-008.1, dashboard-audit scope rules, which all assume one Department | The Solutions of a Project that loses its Department leave search, the Chatbot and the suggestions without notice; those of a Project whose Department changes reach the other Department's people. No spec says what should happen |
| D4 | Audit action outside the enum | wiki AC-009.16 writes action `KNOWLEDGE_SOURCE_CHANGE` (target type `WIKI_SPACE`) vs dashboard-audit AC-002.6 (column `action` limited to `AuditAction`) and AC-002.14 (the list, which has no such value). ticket-repository AC-013.17 and ticket-review AC-018.2 record audit entries without naming an action | The insert is refused by the database constraint: a Confluence link, unlink or sync fails or loses its audit entry |
| D5 | "Resolver of the Project" read two ways | identity ID18, AC-015.2 (`ProjectRoles.isResolver`: a `MEMBER` row; a Project Manager is never a Resolver of the same Project) and jira-app "Resolver member" vs triage T6, AC-008.6, AC-009.8 ("a Ticket Resolver who is a member of the issue's Project": the Workspace Role, which ID4 gives to anyone who is a Resolver of any Project) | A Project Manager of B who is a Resolver of A may mark wrong and confirm duplicates in B on the web but not in the Jira panel. Decide one rule (recommended: `ProjectRoles.isResolver`) and whether a Project Manager may do these actions |
| D6 | An open question left in a spec | wiki AC-009.10 `[NEEDS CLARIFICATION]` (Confluence page restrictions, C2/C2b) vs handoff section 7 (no open question at Done) | wiki STORY-009 cannot be approved as written |
| D7 | Batch progress contract not agreed | import-ticket-list asks `BatchProgress.onIssueDone` to also pass the `BatchDraft` (decision A5); ai STORY-009 passes only position, done and total | Not a bug: import calls `draftBatch` one row at a time until the ai owner answers |

### Applied 07/12 (specs not yet approved; each with a Changelog row, `sdd.ts check` clean)

| Finding | Spec changed | Change |
|---------|--------------|--------|
| A2 (F2) | search | Terms "Workspace Solution", AC-010.2, AC-010.3, `RetrievedSolution.status`, Out of Scope; chatbot's "Required from other modules" row follows |
| A1 (notification side of F1), B12 | notification | Thirteen types (`KNOWLEDGE_GAP_REOPENED`, `DEFAULT_RESOLVER_CLEARED`); Knowledge gap and Project links; `NotificationTarget.jiraIssueKey`; AC-005.10 "Update in Jira" |
| D4 (dashboard side), C1 (F-C1) | dashboard-audit | AC-002.16 (`KNOWLEDGE_SOURCE_CHANGE`, `WIKI_SPACE`); the dashboard's days in the Workspace's time zone (AC-004.2, AC-004.3, AC-006.2, AC-007.5, contract) |
| D7 | ai, import-ticket-list | ai AC-009.4 and `BatchProgress.onIssueDone(…, BatchDraft draft)`; import's stop-gap sentence removed |

Still open: the ticket-review side of F1 (STORY-010 retired, STORY-020), F3, F4, F5, F6, F8, F9, the F-B rows other than B12,
D1, D2, D3, D5, D6, and the audit actions of ticket-repository AC-013.17 and ticket-review AC-018.2 — they change
approved specs or need a PO decision.

---

## Proposed fixes

### F1 — Review notifications go through `notification` (fixes A1, A7)

Keeps both user decisions: N3 (notification sends every email) and KAN-464 (the review email leads to the Jira
issue, where the author edits the Solution).

**ticket-review**
- D-R7 reworded: "ticket-review calls `NotificationService.notify` (notification N1, N2) after its transaction commits
  and never composes an email itself."
- STORY-010 retired (AC-010.1–010.9 removed). New STORY-020 "Tell people about review events", one new AC each:
  - WHEN a Solution Form ticket or a ticket of source Update enters Pending review, THE backend SHALL call `notify`
    with SOLUTION_WAITING_REVIEW, target the Ticket, recipients the Project Managers of its Project (`ProjectRoles`).
  - WHEN a Reject, Request Changes or Approve decision commits, THE backend SHALL call `notify` once per decided
    Ticket with SOLUTION_REJECTED (text = the reason), SOLUTION_CHANGES_REQUESTED (text = the comment) or
    SOLUTION_APPROVED, recipient the writer.
  - IF a decided Ticket has no writer Account, THEN THE backend SHALL call no `notify` for it and still call it for
    the other Tickets (was AC-010.5).
  - WHEN AC-017.3 moves a Ticket to Needs update, THE backend SHALL call `notify` with SOLUTION_NEEDS_UPDATE, text =
    the signal reason, recipients the writer and the Project Managers of its Project.
  - WHEN AC-018.2 stores an update assignee, THE backend SHALL call `notify` with SOLUTION_UPDATE_ASSIGNED, recipient
    the assignee.
  - WHEN JOB-02 runs, THE job SHALL call `notify` with REVIEW_DEADLINE_NEAR for each Ticket of notification N4.
  - IF `notify` fails, THEN THE decision SHALL stay committed and THE API SHALL answer as on success (notification N9).
- "Required from other modules": add `notification` (`NotificationService.notify`, types of N2) and `identity`
  (`ProjectRoles.projectManagers`).

**notification**
- `notify` takes, for a Solution target, the optional Jira source key of the Ticket.
- New AC: WHEN the email of SOLUTION_REJECTED or SOLUTION_CHANGES_REQUESTED is queued for a Solution with a Jira
  source key and the Workspace's Jira site is an https URL, THE email SHALL also carry the button "Update in Jira"
  to `<Jira site URL>/browse/<key>` (as ticket-review AC-010.8 did); otherwise only "Open in T-Solve".
- N3: drop "Proposed shared changes" for ticket-review once F1 is applied there.

### F2 — The Chatbot reads Solutions in Needs update (fixes A2)

**search** (spec not yet approved, so no code lock is lost)
- AC-010.3 reworded: "IF a ticket is not `PUBLISHED` or `NEEDS_UPDATE`, its Department is not `ACTIVE`, its Solution
  scope is `PROJECT`, or its similarity is below `minSimilarity`, THEN THE backend SHALL leave it out …".
- AC-010.2: each hit also carries `status` (`PUBLISHED` | `NEEDS_UPDATE`); `RetrievedSolution` gains `status`.
- Out of Scope: delete the line "A Solution in Needs update in the Chatbot's sources … Published Solutions only".
- `nearestInProjectDepartment` unchanged (Published only): triage must never send a Needs update Solution in the
  Automatic comment.

### F3 — Review deadline in working days (fixes A3)

**Recommended:** working days of the Workspace's Working hours. It follows the brief (no weekend counted), already
matches notification N4, and `reviewRange` stays a whole number.
**Alternative (no code change):** calendar days everywhere; then reword the brief and N4 ("N days") and drop
ticket-review from workspace's `WorkingHours` consumers.

If recommended:
- **ticket-review:** GBR-10 rule reworded: the review due date is the entry date in the Workspace's time zone plus
  `reviewRange` working days (the weekdays of `WorkingHours`); AC-007.4, AC-013.5 (send-back) and AC-014.3, AC-014.4
  (JOB-02 expiry) use the same rule and the Workspace's time zone instead of "Vietnam time". Add `workspace`
  `WorkingHours` to "Required from other modules".
- **project-integration:** `reviewRange` means working days; label "Review deadline (working days)"; MSG44 text
  "Review deadline must be a whole number of working days, 1 or more."; remove the "Proposed shared changes" line on
  this point.
- **Brief (PO):** "the review deadline counts in working days of the Working hours".

### F4 — Accuracy by threshold on Project Detail (fixes A4)

**project-integration**
- P14 reworded: "Project Detail shows triage's accuracy by threshold (triage STORY-010) beside the confidence
  threshold."
- New AC: WHEN the Settings tab of Project Detail loads for a Project Manager of the Project, THE web app SHALL call
  `GET /api/v1/projects/{projectId}/suggestion-accuracy` and show, for each threshold, the accuracy triage returns,
  or "Not enough data" while the Project has fewer than 30 Reporter answers.
- New AC: IF that call fails, THEN THE web app SHALL show MSG06 in place of the table and keep the rest of the tab
  usable.
- "Required from other modules": add `triage` (the endpoint of AC-010.1).
- triage and dashboard-audit: no change.

### F5 — Duplicate detection also for `tsolve-asked` Issues (fixes A5)

**Recommended:** run triage, post nothing. An Issue created after Ask T-Solve found no answer is exactly the case
where another person may already have an open Issue for the same incident.
**Alternative (no code change):** keep the skip and reword the brief: "Duplicate detection runs for every new Issue
except one created from Ask T-Solve".

If recommended:
- **tracker:** AC-011.8 reworded: "IF the new issue has the label `tsolve-asked`, THEN THE tracker SHALL store the
  suggestion result and run the suggestion job as for any issue, pass `askedBefore` true to `SuggestionSearch`, and
  post no Automatic comment"; AC-003.1 drops the `tsolve-asked` exception.
- **triage:** T4 gains the Complex reason `ASKED_BEFORE`, checked first; Possible duplicate and the Knowledge gap
  event still run. `IssueSuggestion.complexReason` gains `ASKED_BEFORE`.
- **jira-app:** AC-015.13 drops "created from Ask T-Solve with `tsolve-asked`"; the `tracker` row of "Required from
  other modules" follows.
- dashboard-audit: no change. These Issues count as Complex in coverage.

### F6 — The Solution Form uses the new AI operations (fixes A6)

**jira-app**
- AC-005.7: new failure path: IF the tracker outcome of the Issue (`IssueOutcomes`) is SOLVED_AUTOMATICALLY or
  CLOSED_NO_RESPONSE, or its timeline has DUPLICATE_LINKED, THEN THE server SHALL create no Draft. Without this, the
  Done transition T-Solve makes itself creates a Draft and starts the daily reminder.
- AC-005.11 reworded: the job calls `SolutionAiService.draftOnResolve(issue, outcome)` with the mapping listed by
  `ai`. On an empty result it leaves the Draft of AC-005.7 as it is.
- New AC (merge suggestion): WHEN the user clicks Finish, THE server SHALL call `mergeCandidate(userId, content)`;
  IF it returns a Solution, THEN THE Jira App SHALL show "Very close to {title} ({similarity})" with "Open it",
  "Solved with this Solution" (F9) and "Submit anyway", and SHALL submit only on "Submit anyway".
- New AC (scan): WHEN the user clicks Finish, THE server SHALL call `SensitiveDataScanner.scan(sections)`; IF it
  returns findings, THEN THE Jira App SHALL list each one's kind, section and masked excerpt and submit only when the
  user confirms; IF `aiChecked` is false, THEN THE Jira App SHALL also show "AI could not check this text".
- New AC: IF `mergeCandidate` or `scan` fails, THEN THE Jira App SHALL submit as before; neither blocks Finish.
- "Required from other modules", `ai` row reworded: `SolutionAiService.draftOnResolve`, `mergeCandidate`,
  `rewrite` and `SensitiveDataScanner.scan`.

### F8 — Default threshold wording (A8)

**project-integration:** AC-018.1 names where each value in `defaults` comes from: `SUGGESTION_MIN_SIMILARITY` and
the four `REVIEW_NEEDS_UPDATE_*` variables, read the same way as triage and ticket-review read them.

### F9 — A Resolver can solve an Issue with an existing Solution (fixes A9, B3)

Keeps both readings: Reporter Solved (ai, no draft) and Resolver use (DA13). No change to `ai`.

- **jira-app:** new AC: WHILE the Solution Form is open for a Resolver member, THE Jira App SHALL offer "Solved with
  an existing Solution" with the suggested Solution, or the merge candidate of F6. WHEN the user confirms, THE server
  SHALL record the use through ticket-repository, delete the user's Draft and submit no Solution. IF the chosen
  Solution is no longer Published or Needs update, THEN THE server SHALL refuse with 409 and change nothing.
- **ticket-repository:** new AC: store one use per Issue (`issue_key`, `ticket_id`, `account_id`, `used_at`); add
  it to the Ticket's use count (brief story 31); record a use also when tracker publishes "issue closed" with the
  outcome SOLVED_AUTOMATICALLY (`bestTicketId`, no Account).
- **ticket-repository:** expose `SolutionUses.forIssues(Collection<String> issueKeys)` →
  `Map<String, SolutionUse(UUID ticketId, UUID accountId, Instant usedAt)>`, Resolver uses only (`accountId` not
  null), as dashboard-audit DA13 reads.

### F-B — The missing ports

| # | Provider | Proposed contract |
|---|----------|-------------------|
| B1 | project-integration | `AssistSettingsHistory`: `Optional<Instant> firstEnabledAt(UUID projectId)`, `List<ThresholdChange> thresholdChanges(UUID projectId, Instant from, Instant to)`, `ThresholdChange(Instant at, BigDecimal oldValue, BigDecimal newValue)` (null = Workspace default). Recorded by `PUT …/settings` and by activation. A Project already active when the change ships gets the changeset time as `firstEnabledAt`; this has to be said, because the MTTR baseline starts from that time |
| B2 | tracker | `TrackerIssueHistory.issues(String projectKey, Instant since)` → `List<TrackerIssueRecord(key, createdAt, resolvedAt, statusCategory, statusCategoryChangedAt, reporterAccountId)>`, one JQL search through the existing `JiraClient` gateway; empty on any Jira failure, which the dashboard job records as a failed run |
| B3 | ticket-repository | See F9 |
| B4 | triage | Adopt `TriageKnowledgeGapEvent` exactly as the knowledge-gap spec writes it, published once per Issue key in the transaction that stores the suggestion result when the Confidence is null or below the threshold |
| B5 | triage | Name a Java service, for example `IssueAssistPanel`: `detail(issueKey, accountId)` (the AC-009.4 result + `duplicateOpen` + `markedWrong`), `confirmDuplicate` / `dismissDuplicate(issueKey, accountId)` with the AC-009.7, AC-009.8 checks, `markWrong(issueKey, accountId, reason)` with the AC-008.x checks, `wrongReasons()`, `detailPath(issueKey)` |
| B6 | identity | Expose `JiraSync.requestRun()` → `UUID runId` (the run already queued when one is waiting) and publish `JiraSyncFinished(UUID workspaceId, UUID runId)` after a committed run; confirm decision ID1 |
| B7 | tracker | `TrackerProjectRef(key, name, categoryId, categoryName)`; category fields null when the project has none |
| B8 | identity | Implement `KnowledgeGapAssignees` exactly as knowledge-gap declares it |
| B9 | ticket-repository, wiki | `GapLinks.solution` (ticket-repository, Published only, AC-008.1 rule); `GapLinks.wikiPage` (wiki, AC-001.8 rule). Two beans of one interface: split it into `GapSolutionLinks` and `GapWikiLinks`, or let knowledge-gap compose two ports |
| B10 | ticket-review | Change AC-009.13 (feedback endpoint): add codes `NEEDS_UPDATE` (reason = latest NEEDS_UPDATE decision), `NEW_VERSION_OPEN`, `UNPUBLISHED` (manager name, optional reason), for every member of the Issue's Project |
| B11 | ticket-review | "Required from other modules": `search` `TicketFeedbackChangedEvent` (D-R4 trigger) and `TicketFeedbackCounts` (AC-017.1 counting) |
| B12 | notification | Catalogue goes to 13 types: `KNOWLEDGE_GAP_REOPENED` (sender knowledge-gap, target Knowledge gap, recipients the assignee, email no, "Knowledge gap reopened") and `DEFAULT_RESOLVER_CLEARED` (sender project-integration, target Project, recipients the Project Managers, email no, text as project-integration proposes) |
| B13 | worker | AC-004.2 reworded: an email queued with no Workspace bound is stored in the platform outbox of the Jobs database and sent by the same sender; nothing else may queue one |
| B14 | platform | Apply the three workspace requests as written |

### F-C1 — Time zone (C1)

**dashboard-audit:** period dates (AC-004.2, AC-005.2) and the nightly job days (AC-007.5) use the time zone of
`WorkingHours` instead of `Asia/Ho_Chi_Minh` (same default value).

## Order of work

1. Apply first, because built as written they cause bugs: F1 (ticket-review, notification), F2 (search), F6 and F9
   (jira-app, ticket-repository).
2. PO decides A3 and A5 (recommended or alternative), then F3 and F5.
3. F4, F8, F-C1 and the F-B rows, each on its provider's Change Mode branch.

Re-approval needed after these edits: ticket-review, project-integration, tracker, triage, jira-app,
ticket-repository, identity, worker and platform are approved today, so editing them locks their code until approved
again. search, chatbot, ai, dashboard-audit and notification are not yet approved, so fixing them now costs nothing.

## E. Applied 08/12 — every open finding, with the decision taken

User (Đặng Nhật Minh), 08/12: "fix them all". Where a PO decision was open, the recommended option above was taken
(standing rule: pick the best option and log it here). Every spec below has a Changelog row and passes `sdd.ts check`.
Tasks for the new stories are not added: each module owner adds them (plan skill, Change Mode step 5).

### Decisions

| # | Question | Options | Chosen | Why |
|---|----------|---------|--------|-----|
| A1/A7 | Who sends review emails and notifications | ticket-review composes / `notification` sends | `notification` sends; ticket-review calls `notify` (STORY-010 reworded, new STORY-020) | Keeps N3 and KAN-464; one email per event. STORY-010 is kept (reworded, five ids removed) instead of retired, so its implemented tasks still trace |
| A3 | Review deadline unit | working days / calendar days | Working days of `WorkingHours` (ticket-review D-R8) | Brief, notification N4 and workspace already say it |
| A4 | Where accuracy by threshold shows | Project Detail / Dashboard / nowhere | Project Detail, Settings tab (project-integration AC-018.11, AC-018.12) | Next to the threshold it helps choose; triage's API exists |
| A5 | `tsolve-asked` Issues | triage them, no comment / keep the skip | Triage them, no Automatic comment, hand to a Resolver; Complex reason `ASKED_BEFORE` | The brief runs duplicate detection for every Issue; this Issue is where a duplicate is most likely |
| A6 | Callers of `draftOnResolve`, `mergeCandidate`, `scan` | jira-app calls them / drop them | jira-app AC-004.11–004.13, AC-005.11, AC-005.13 | Brief stories 30, 32, 33 |
| A9/B3 | Who records "solved with an existing Solution" | jira-app + ticket-repository / leave null | jira-app AC-004.14 records it through ticket-repository STORY-014 (`SolutionUses`) | Dashboard DA13 (user decision 07/12) |
| D1 | Who may open a Solution | Solution scope rule / Department only | Solution scope rule in ticket-repository AC-008.1 | Department-only leaked PROJECT Solutions and refused COMPANY ones |
| D2 | Chatbot and DEPARTMENT scope | keep (glossary reworded) / filter | Keep; glossary "Solution scope" reworded | User decision 05/12 (WP-04) chose it; no code change |
| D3 | Project with no or another Department | Solutions follow the Project / pinned | Follow the Project's current Department (ticket-repository D54, project-integration P6); none = "Waiting to complete" (P7), found by nobody | Matches the code (Department read at query time) and P7 already tells the Project Managers |
| D4 | Audit actions | name them | `SOLUTION_VERSION_CHANGE`, `UPDATE_ASSIGNED` (dashboard-audit AC-002.17) | The `AuditAction` constraint refuses an unnamed action |
| D5 | "Resolver of the Project" | `ProjectRoles.isResolver` / Workspace Role | `ProjectRoles.isResolver`; a Project Manager of that Project is not one (triage T6) | Same rule as identity ID18 and jira-app |
| D6 | Confluence page restrictions (C2, C2b) | proposal / map / skip | Proposal: restricted pages for Knowledge Managers only, out of AI; space permissions not mapped | Brief story 80; same rule the user took for C1b–C9 |
| N1 | Complex Issues below the threshold reach nobody | hand every Complex Issue over / keep | Hand over every reason except `ASSIST_OFF` (tracker AC-016.2) | Brief: "Every other Issue … goes to a Resolver"; a Project with Assist off chose no automation |
| N2 | Old KAN-128/129 and KAN-127 requirements | delete / mark | Headings marked "retired 06/12, history only" | The intro already said so; the texts stay for history |
| N3 | `scope` names two things | rename / explain | Explained in the glossary and the ticket-repository contract | Renaming the CSV column breaks every template in use |
| B9 | `GapLinks` has two implementers | one port per provider / one bean composing both | `GapSolutionLinks` (ticket-repository AC-014.6) and `GapWikiLinks` (wiki AC-001.13) | One implementer per interface |

### Specs changed

| Spec | Approved before? | Findings |
|------|------------------|----------|
| ticket-review | yes | A1, A3, A7, B10, B11, D4 |
| notification | yes | A1 (catalogue senders) |
| dashboard-audit | yes | D4, B1–B3 references |
| ticket-repository | yes | D1, D3, D4, A9, B3, B9, N3 |
| triage | yes | A5, D5, B4, B5 |
| tracker | yes | A5, N1, B2, B7 |
| jira-app | yes | A5, A6, A9, B5 |
| project-integration | yes | A3, A4, A8, B1, B6, B7, D3, N2 |
| identity | yes | B6, B8 |
| knowledge-gap | yes | B4, B8, B9 |
| wiki | no (changed since approval) | D6, B9 |
| worker | yes | B13 |
| platform | yes | B14 |
| workspace, platform-console, search | yes | contract text only, no criterion |
| glossary, brief | — | D2, N3; N1 |

Every approved spec above is locked again until the user approves it (`sdd.ts approve <module>`).
