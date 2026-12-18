---
module: tracker
date: 2026-12-09
iteration: 2
total_tasks: 13
owner: Dev
---

# Tasks: tracker — iteration 2 (KAN-544)

Spec: `artifacts/03-modules/tracker/spec.md` · Design: `artifacts/04-plans/tracker/iteration-2/design.md`
(master: `artifacts/04-plans/tracker/design.md`). Base package `backend/src/main/java/vn/tsolve/tracker/` (below:
`tracker/`), tests in `backend/src/test/java/vn/tsolve/tracker/` (below: `test/tracker/`). Test first: each task
starts with failing tests whose method names cite the AC id (`…_AC_021_1`) or the edge row (`…_E69`). Each task
ends with `mvn spotless:apply`, the targeted tests green, and `mvn verify` on the PR's CI. One feature per commit,
branch `feat/KAN-544-tracker-issue-assist` (team rule `<type>/KAN-<n>-<module>-<desc>`).

Order: STORY-021 foundation (Tasks 24–28), then STORY-020 (29–30), then STORY-018 (31–36). Decisions
OD1–OD11 (design, top) were decided by the user on 09/12 (every recommendation); a task names the ones it is written
against. The spec is approved and not edited here; OD9's endpoint goes through Change Mode in a separate PR before
Task 28 (Task 28 waits for it).

## Task 24: Outcome and timeline storage, `IssueOutcomes`

**Story:** STORY-021
**Feature:** issue-assist-timeline
**Description:** Changeset `075-tracker-issue-assist.sql` (design "Data Model"; the OD10 columns too if the user
picks OD10 (b); renumber at merge) and its include. `SuggestionResult` maps the new columns read-only;
`SuggestionResultRepository` gains the conditional updates (outcome, resolver, countdown state). New
`IssueAssistEvent` entity and repository. `IssueAssistRecorder` (+ impl): one transaction, dedupe key skipped
on conflict, COMMENTED → countdown PENDING from the event time, outcome leaving WAITING_FOR_REPORTER → a running
countdown STOPPED, `text` only on ANSWERED. `IssueOutcomes` (+ impl): `of(issueKey)` and `timeline(issueKey)`
oldest first, names from identity `AccountDirectory`.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/075-tracker-issue-assist.sql`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `tracker/entity/SuggestionResult.java`, `tracker/repository/SuggestionResultRepository.java`
- Create: `tracker/entity/IssueAssistEvent.java`, `tracker/repository/IssueAssistEventRepository.java`, `tracker/dto/IssueOutcome.java`, `tracker/dto/TimelineEventType.java`, `tracker/dto/ActorType.java`, `tracker/dto/TimelineEvent.java`, `tracker/dto/IssueTimelineEntry.java`, `tracker/dto/IssueOutcomeView.java`, `tracker/service/IssueAssistRecorder.java`, `tracker/service/impl/IssueAssistRecorderImpl.java`, `tracker/service/IssueOutcomes.java`, `tracker/service/impl/IssueOutcomesImpl.java`
- Test: `test/tracker/service/impl/IssueAssistRecorderImplTest.java`, `test/tracker/service/impl/IssueOutcomesImplTest.java`, `test/tracker/repository/SuggestionResultRepositoryIT.java` (new columns, CHECKs, conditional updates, `uq_issue_assist_event_dedupe`, cascade)
**Tests:** AC-021.6 outcome, Resolver and timeline (type, time, actor, reason) newest last, stable on equal times (row 78);
AC-021.7 `text` refused on any event but ANSWERED by the recorder and by the CHECK (row 76); names from
`AccountDirectory`, SYSTEM / REPORTER labels, a renamed Account (row 77); COMMENTED sets PENDING; a hand-over outcome
stops a running countdown; a repeated dedupe key records once (row 69, storage half). A changeset IT runs it on a
database holding `suggestion_result` rows (they keep their data, outcome NULL).
**Dependencies:** OD10 answered
**Estimated size:** medium

---

## Task 25: Ports, inline defaults and the notification bridge

**Story:** STORY-021, STORY-018
**Feature:** issue-assist-ports
**Description:** Declare the tracker's ports of design "Ports and inline defaults" in `tracker/service` with the
owners' shapes: `AutoCloseSettings` + `dto/AutoClose`, `ProjectResolvers`, `ResolverJiraAccounts` (OD4),
`AutomaticCommentPoster`, `IssueAssistNotifier` + `dto/IssueNotice`. The workspace ports (`WorkingHours`,
`WorkspaceSuspension`) are not touched here: Task 32 adds them. No stand-in
class and no `@ConditionalOnMissingBean`: one package-private consumer helper `IssueAssistPorts`
(`tracker/service/impl`, not an implementation of any port) holds an `ObjectProvider` per port and returns
`getIfAvailable()` or the inline default of the design table (AutoClose off 8/16; Resolvers and Project Managers from
identity `ProjectRoles`, no default Resolver; no Jira account id; poster logs only). `IssueAssistReasons`: reason code → fixed English sentence. Bridge
`vn.tsolve.integration.IssueAssistNotificationBridge implements IssueAssistNotifier` → `NotificationService.notify`
with ISSUE_HANDED_OVER / ISSUE_ACTION_FAILED, target ISSUE (key, title, key, Jira key, project key); empty
recipients → no call; a failure logged with type, issue key and recipient count only.
**Files:**
- Create: `tracker/service/AutoCloseSettings.java`, `tracker/dto/AutoClose.java`, `tracker/service/ProjectResolvers.java`, `tracker/service/ResolverJiraAccounts.java`, `tracker/service/AutomaticCommentPoster.java`, `tracker/service/IssueAssistNotifier.java`, `tracker/dto/IssueNotice.java`
- Create: `tracker/service/impl/IssueAssistPorts.java`, `tracker/service/impl/IssueAssistReasons.java`
- Create: `backend/src/main/java/vn/tsolve/integration/IssueAssistNotificationBridge.java`
- Test: `test/tracker/service/impl/IssueAssistPortsTest.java`, `test/tracker/IssueAssistContextIT.java` (`@SpringBootTest` on the project's existing test database setup), `backend/src/test/java/vn/tsolve/integration/IssueAssistNotificationBridgeTest.java`
**Tests:** AC-018.3 no `AutoCloseSettings` bean → off 8/16; with a bean → its answer; AC-021.2 no `ProjectResolvers`
bean → Resolvers and Project Managers from `ProjectRoles`, no default; no `ResolverJiraAccounts` → empty; `@SpringBootTest`: the
application context starts with none of the project-integration, identity-adapter or KAN-543 beans and
`IssueAssistPorts` answers the defaults (row 106); AC-021.1/AC-021.2/AC-021.5 the bridge sends the N2 type, target
and event key it is given, nothing for no recipients, never throws.
**Dependencies:** none (parallel with Task 24)
**Estimated size:** medium

---

## Task 26: Read an Issue's state and set its assignee

**Story:** STORY-021
**Feature:** jira-issue-assign
**Description:** `TicketTrackerClient` / `JiraClient`: `issueState` (`GET /rest/api/3/issue/{key}?fields=status,
priority,assignee,reporter,project` → `TrackerIssueState`), `assign` (`PUT …/assignee`), `selfAccountId`
(`/myself`, reused by `findComment`). Status-only exceptions, no body kept. Check that the Jira App manifest has the
scopes for assignee, link, transition and property writes; if not, report it as a jira-app change (do not edit the
manifest here).
**Files:**
- Modify: `tracker/client/TicketTrackerClient.java`, `tracker/client/JiraClient.java`
- Create: `tracker/dto/TrackerIssueState.java`
- Test: `test/tracker/client/JiraClientIssueStateTest.java`
**Tests:** AC-021.1 the state fields read from a sample body (null assignee, JSM `projectTypeKey`), the assignee PUT
body; AC-021.5 403/400 on assign → `JiraRejectedException` with the status, 503/timeout → `JiraUnavailableException`;
gateway Bearer URL (AC-012.9); AC-021.7 no body in the exceptions.
**Dependencies:** none
**Estimated size:** small

---

## Task 27: Hand an Issue to a Resolver

**Story:** STORY-021
**Feature:** issue-handover
**Description:** `IssueHandover.handOver(issueKey, outcome, cause)` as design "Hand-over": keep the assignee (OD3),
else the default Resolver through `ResolverJiraAccounts` + `assign` (OD4), else unassigned and every Resolver told
(OD2); the AC-021.5 path for every refusal; Jira read unavailable → rethrow with nothing recorded; one
`IssueAssistRecorder.record` call; notifications after it through `IssueAssistNotifier` with the event keys of the
design.
**Files:**
- Create: `tracker/service/IssueHandover.java`, `tracker/service/impl/IssueHandoverImpl.java`, `tracker/dto/HandoverResult.java`
- Test: `test/tracker/service/impl/IssueHandoverImplTest.java`
**Tests:** AC-021.1 current assignee kept, HANDED_OVER, the linked Resolver told; no assignee → default assigned in
Jira, HANDED_OVER, default told; AC-021.2 no default → unassigned, every Resolver told once; no Resolver → PMs
ISSUE_ACTION_FAILED (row 73); AC-021.5 Jira refuses (403, 400), no Jira id for the default (inline default), no Jira
account → Resolver kept, ACTION_FAILED reason, PMs told (row 71); unlinked assignee (row 70); Jira 503 on the read →
exception, nothing recorded or told (row 72); the same cause twice → one event, one notification (row 69); outcome
argument stored and null keeps it.
**Dependencies:** Tasks 24, 25, 26; OD2, OD3, OD4
**Estimated size:** medium

---

## Task 28: A Project Manager reassigns the Resolver

**Story:** STORY-021
**Feature:** issue-reassign
**Description:** After the separate OD9 spec-change PR (endpoint row in "Exposed by this module") is approved by the user: OpenAPI path `PUT /api/v1/issue-assist/{issueKey}/resolver`
(`ReassignRequest {resolverId}` → 204; 400, 403, 404, 503 Problems) and `npm run generate:api`; `IssueAssistActions`
interface with `reassign` only (Tasks 29 and 30 add the duplicate methods, so no method is ever left without its
body); `IssueAssistActionsImpl.reassign` as design "Reassign"; `IssueAssistActionException(Failure)` mapped to
ProblemDetail through the team's `GlobalExceptionHandler` codes (no module handler); controller with the signed-in
Account as actor.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml` (+ generated `frontend/src/shared/api/generated/**`)
- Create: `tracker/service/IssueAssistActions.java`, `tracker/service/impl/IssueAssistActionsImpl.java`, `tracker/exception/IssueAssistActionException.java`, `tracker/controller/IssueAssistResolverController.java`, `tracker/dto/ReassignRequest.java`
- Test: `test/tracker/service/impl/IssueAssistReassignTest.java`, `test/tracker/controller/IssueAssistResolverControllerTest.java`
**Tests:** AC-021.3 Jira assignee set, `resolver_id` changed, REASSIGNED with the PM, the old and the new Resolver;
AC-021.4 caller not a PM of this Project, target not a Resolver of it → 403 MSG08, no Jira call, nothing stored
(row 74); AC-021.5 Jira refuses → Resolver kept, reason, PMs told; Jira 503 → 503 MSG06, nothing stored; bad key,
unknown key, missing `resolverId` → 400 / 404 / 400 (row 75); no session → 401.
**Dependencies:** Tasks 24–27; OD4; OD9 spec-change PR approved by the user
**Estimated size:** medium

---

## Task 29: Confirm a Possible duplicate

**Story:** STORY-020
**Feature:** duplicate-confirm
**Description:** Client `issueLinkType(account, name)` (`GET /rest/api/3/issueLinkType`) and `linkIssues(account,
type, issueKey, otherKey)` (`POST /rest/api/3/issueLink`); first check the inward/outward direction on the development
site so the Issue reads "duplicates <other>", and note the result in the PR. `confirmDuplicate` as design
"STORY-020": already CONFIRMED → no call; type missing → `LINK_TYPE_MISSING`; 4xx → `JIRA_REFUSED`; 5xx →
`JIRA_UNAVAILABLE`; each failure with its reason on the timeline; success → CONFIRMED + DUPLICATE_LINKED; no comment.
**Files:**
- Modify: `tracker/client/TicketTrackerClient.java`, `tracker/client/JiraClient.java`
- Modify: `tracker/service/IssueAssistActions.java`, `tracker/service/impl/IssueAssistActionsImpl.java`, `tracker/exception/IssueAssistActionException.java` (created by Task 28)
- Test: `test/tracker/client/JiraClientIssueLinkTest.java`, `test/tracker/service/impl/IssueAssistDuplicateConfirmTest.java`
**Tests:** AC-020.1 link created with type Duplicate from the Issue to the other, DUPLICATE_LINKED, no
`AutomaticCommentPoster` call; AC-020.3 no Duplicate type (row 79), 403 and 404 on the link (row 80), 503 → the
exception of OD1 and the reason on the timeline; confirm twice → one link (row 81); same key, blank or malformed
`duplicateOfKey` → `IllegalArgumentException`, no Jira call (row 82).
**Dependencies:** Tasks 24, 25, 28 (Task 28 creates `IssueAssistActions`, `IssueAssistActionsImpl` and `IssueAssistActionException`); OD1
**Estimated size:** medium

---

## Task 30: Dismiss a Possible duplicate

**Story:** STORY-020
**Feature:** duplicate-dismiss
**Description:** `dismissDuplicate` as design "STORY-020": after a confirm no change; DISMISSED +
DUPLICATE_DISMISSED once; when eligible (OD8: stored reason POSSIBLE_DUPLICATE and a suggested solution) call
`AutomaticCommentPoster` through `IssueAssistPorts` (no bean → logged, nothing posted); a poster failure propagates
as `JIRA_UNAVAILABLE` with the dismissal kept. **The eligibility check is unit-tested only** (rows set up in the
test) until KAN-543 writes the stored reason and suggestion columns from the suggestion job (OD10 (b)); add an
end-to-end test in KAN-543's job task once it does.
**Files:**
- Modify: `tracker/service/IssueAssistActions.java`, `tracker/service/impl/IssueAssistActionsImpl.java`
- Test: `test/tracker/service/impl/IssueAssistDuplicateDismissTest.java`
**Tests:** AC-020.2 eligible Issue → DISMISSED, DUPLICATE_DISMISSED, the poster called once; no poster bean → logged,
nothing posted, dismissal kept; RESTRICTED_SOURCE, BELOW_THRESHOLD, ASKED_BEFORE (`tsolve-asked`) → no poster call
(row 83); after confirm → nothing; dismiss twice → one event, poster called again (row 84); poster throws → dismissal
kept, exception out (row 85); the countdown starts only when the poster records COMMENTED (recorder seam, Task 24).
**Dependencies:** Tasks 24, 25, 29; OD8, OD10
**Estimated size:** small

---

## Task 31: Jira reads and writes for the countdown

**Story:** STORY-018
**Feature:** jira-countdown-client
**Description:** Client methods of design "Jira client additions" for Task 31: `commentAuthorsSince` (author and
created only — the body is never mapped), `assigneeChangesSince`, `issueProperty` / `setIssueProperty`,
`addComment(..., customerVisible)`, `doneTransition`, `transition`. If KAN-543 has already added the property or
visible-comment methods, reuse them and drop them from this task.
**Files:**
- Modify: `tracker/client/TicketTrackerClient.java`, `tracker/client/JiraClient.java`
- Create: `tracker/dto/TrackerCommentMeta.java`, `tracker/dto/TrackerAssigneeChange.java`
- Test: `test/tracker/client/JiraClientCountdownTest.java`
**Tests:** AC-018.4/018.5 comment authors and assignee changes after `since` only, newest-first pages stop when older
than `since`, at most 10 pages (row 102); AC-021.7 a comment body holding a secret marker reaches no DTO, log or
exception (row 101); AC-018.7 property 404 → empty, PUT body; TR9 `sd.public.comment` sent only when visible;
AC-018.2 `doneTransition` picks the first `done` target, none → empty; status mapping as AC-013.7.
**Dependencies:** none
**Estimated size:** medium

---

## Task 32: Countdown schedule, working time and pause

**Story:** STORY-018
**Feature:** countdown-schedule
**Description:** `CountdownService.tick(now)` of design "STORY-018: the countdown": the pause marker row
`tracker_countdown_pause` (`suspended_at` from `CountdownPauseListener` on platform's `WorkspaceSuspended` /
`WorkspaceReactivated`, plus the `isSuspended()` backstop; `jira_lost_at` when there is no Jira App account or a
401, cleared by a 2xx `selfAccountId`; `paused_since`; one shift of running due times by
`between(paused_since, now)` when the last cause clears); PENDING → REMINDER_DUE with `due = plus(from, X)` only
while AutoClose is on and `WorkingHours` is available; due rows taken oldest first, at most 50 per tick and only
within the first 10 minutes, each claimed for 12 minutes by a conditional update; per-row try/catch; outcome no longer
WAITING_FOR_REPORTER → STOPPED; AutoClose off at the due time → released, nothing done. Reminder, close and stop
checks are package-private collaborators filled in Tasks 33–35 (no-op until then). Add
`vn.tsolve.common.workspace.WorkingHours` and `WorkspaceSuspension` to `IssueAssistPorts` as `ObjectProvider`s with
their inline defaults (no `WorkingHours` bean → empty, so the tick starts and advances nothing; no
`WorkspaceSuspension` → not Suspended); the tracker uses the three `common.workspace` types (`WorkingHours`,
`WorkingHoursSettings`, `WorkspaceSuspension`) as workspace Task 16 creates them and never creates them itself. The listener is added when
platform KAN-240's event records exist; until then only the lost-Jira pause and the backstop are built.
**Files:**
- Create: `tracker/service/CountdownService.java`, `tracker/service/impl/CountdownServiceImpl.java`, `tracker/entity/CountdownPause.java`, `tracker/repository/CountdownPauseRepository.java`, `tracker/service/impl/CountdownPauseListener.java` (after KAN-240)
- Modify: `tracker/repository/SuggestionResultRepository.java` (due rows with limit, claim, shift), `tracker/service/impl/IssueAssistPorts.java` (the two workspace ports)
- Test: `test/tracker/service/impl/CountdownServiceImplTest.java`, `test/tracker/service/impl/CountdownPauseListenerTest.java`, `test/tracker/service/impl/IssueAssistPortsTest.java` (workspace defaults), `test/tracker/IssueAssistContextIT.java` (starts with no workspace bean), `test/tracker/repository/SuggestionResultRepositoryIT.java` (claim and due-row queries)
**Tests:** AC-018.3 off → stays PENDING, no reminder; turned on later → due from the comment (row 89); AC-018.6
`WorkspaceSuspended` sets `suspended_at` and the tick does nothing; `WorkspaceReactivated` after two days shifts due
times by that working time; Suspended and Jira lost overlapping → one shift from the first cause to the last clear
(row 90); no Jira account or a 401 → `jira_lost_at`, a later 2xx `/myself` clears and shifts (row 91); worker down an
hour with no cause → no shift (row 107); AC-018.7 due counted with a fake `WorkingHours` (row 92); no
`WorkingHours` bean → empty, no guessed hours, nothing started; no `WorkspaceSuspension` bean → not Suspended; the
context starts without either workspace bean (row 106); two ticks on one row → one claim; 200 due rows → 50 handled, the rest next
tick; the 10-minute budget stops taking rows (row 86); an answered Issue → STOPPED.
**Dependencies:** Tasks 24, 25; workspace Task 16 (owns the three `vn.tsolve.common.workspace` files); OD6, OD7; platform KAN-240 for the listener part
**Estimated size:** medium

---

## Task 33: Stop the countdown

**Story:** STORY-018
**Feature:** countdown-stops
**Description:** `CountdownStopCheck` as design (order: not open, Reporter comment, assigned by a person, Resolver
comment, urgent priority), called before each step with the Issue state read once. Reporter comment →
`IssueHandover.handOver(key, HANDED_TO_PERSON, "REPORTER_COMMENTED")` first; the countdown stops only through the
recorder when that outcome is recorded; `JiraUnavailableException` → nothing recorded, the row released still due,
the next tick retries. The others → STOPPED + COUNTDOWN_STOPPED with the reason code.
**Files:**
- Create: `tracker/service/impl/CountdownStopCheck.java`
- Modify: `tracker/service/impl/CountdownServiceImpl.java`
- Test: `test/tracker/service/impl/CountdownStopCheckTest.java`
**Tests:** AC-018.4 Reporter comment after the Automatic comment → handed over, HANDED_TO_PERSON, then STOPPED;
hand-over meets Jira 503 → nothing recorded, row still REMINDER_DUE and retried next tick (row 105); AC-018.5
priority High / Highest (row 97), assignee changed by a person (OD5), Resolver comment → stopped with reason; Issue in
Done → stopped `ISSUE_NOT_OPEN` (row 96); Jira default assignee or T-Solve's own assignment → continues (row 98);
Reporter comment before the Automatic comment, non-Resolver comment → continues (row 99).
**Dependencies:** Tasks 27, 31, 32; OD5
**Estimated size:** medium

---

## Task 34: Post the reminder

**Story:** STORY-018
**Feature:** countdown-reminder
**Description:** `ReminderText` (OD11; close time in `WorkingHours.current().timeZone()`, prefix "T-Solve reminder:"),
`AssistIssueProperty` (read, merge `reminded`, write `tsolve.assist`, keeping other keys), and the REMINDER_DUE step
of design "Reminder".
**Files:**
- Create: `tracker/service/impl/ReminderText.java`, `tracker/service/impl/AssistIssueProperty.java`
- Modify: `tracker/service/impl/CountdownServiceImpl.java`
- Test: `test/tracker/service/impl/CountdownReminderTest.java`, `test/tracker/service/impl/ReminderTextTest.java`
**Tests:** AC-018.1 one reminder naming the close time, `reminded` written, REMINDED, CLOSE_DUE at reminder + Y;
AC-018.7 `reminded` already in the property → no post, its time adopted (row 88); comment found by prefix → no
post (row 87); TR9 customer-visible on a `service_desk` project (row 100); property read or write fails → step
retried, nothing recorded; AC-018.3 off at due time → nothing posted.
**Dependencies:** Tasks 31, 32, 33; OD11
**Estimated size:** medium

---

## Task 35: Close for no response

**Story:** STORY-018
**Feature:** countdown-close
**Description:** The CLOSE_DUE step of design "Close": transition to Done, the conditional outcome update,
CLOSED_NO_RESPONSE, `closed_at`, FINISHED and `IssueClosedEvent(issueKey, CLOSED_NO_RESPONSE, bestTicketId)` published
in the transaction; AC-018.8 on no Done transition, a 4xx, or the third unavailable attempt: `handOver` first, the
countdown stopped only by the recorded outcome; `JiraUnavailableException` → row stays CLOSE_DUE, next tick retries.
**Files:**
- Create: `tracker/event/IssueClosedEvent.java`
- Modify: `tracker/service/impl/CountdownServiceImpl.java`, `tracker/repository/SuggestionResultRepository.java`
- Test: `test/tracker/service/impl/CountdownCloseTest.java`
**Tests:** AC-018.2 open Issue after Y → transitioned, CLOSED_NO_RESPONSE outcome and event, "issue closed" published
once after commit; still-open check fails (Done already, urgent) → no transition; AC-018.8 no Done transition
(row 94), 403 on the transition, 503 on three ticks (row 95) → left open, HANDED_TO_PERSON, hand-over with the reason,
PMs told; hand-over meets Jira 503 → nothing recorded, row still CLOSE_DUE (row 105); Reporter answered SOLVED
meanwhile → outcome not overwritten (row 93).
**Dependencies:** Tasks 27, 31, 32, 33
**Estimated size:** medium

---

## Task 36: Run the countdown on the worker

**Story:** STORY-018
**Feature:** countdown-job
**Description:** `CountdownRegistration` (recurring `tracker-countdown`, `*/15 * * * *`, Asia/Ho_Chi_Minh),
`CountdownDispatchHandler` (one `CountdownJobRequest` per Active Workspace) and `CountdownJobHandler` (`retries = 0`,
inactive Workspace skipped, `runInTenant` → `tick(clock.instant())`, failure logged with the Workspace id and
exception class), all `@ConditionalOnProperty(tsolve.worker.enabled)`, like JOB-02.
**Files:**
- Create: `tracker/service/impl/CountdownRegistration.java`, `tracker/service/impl/CountdownDispatchHandler.java`, `tracker/service/impl/CountdownJobHandler.java`, `tracker/dto/CountdownDispatchRequest.java`, `tracker/dto/CountdownJobRequest.java`
- Test: `test/tracker/service/impl/CountdownJobHandlerTest.java`, `test/tracker/service/impl/CountdownDispatchHandlerTest.java`
**Tests:** AC-018.1/AC-018.2 the job runs the tick in the Workspace's tenant; the recurring schedule is every 15 minutes, longer than the 10-minute tick budget plus one claimed step; one Workspace failing does not stop the
others and one Issue failing does not stop the tick (row 103); inactive Workspace skipped (AC-018.6); the job carries
only the Workspace id; no bean with the worker off (row 104).
**Dependencies:** Task 32
**Estimated size:** small
