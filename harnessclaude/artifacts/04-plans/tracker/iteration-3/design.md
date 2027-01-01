---
module: tracker
date: 2026-12-14
iteration: 3
---

# Design: tracker — iteration 3 (KAN-543: Automatic comment, answer page, reopen; WP-18 KAN-517)

Master: artifacts/04-plans/tracker/design.md
Spec: artifacts/03-modules/tracker/spec.md (approved 14/12, version b0faed13) · Tasks: `iteration-3/tasks.md`
Iteration 2 (KAN-544): `iteration-2/design.md` — its seams are used here unchanged.

Scope: the suggestion job's new shape (AC-011.4, 011.8, 011.12; triage TP1/TP2), STORY-016 (Automatic comment and
the Complex path), STORY-017 (answer tokens, public answer API and page), STORY-019 (reopen recorded from Jira),
and the shapes others wait for (`IssueClosedEvent` filled, `IssueReopenedEvent`, `ReportedIssues`). Backend and the
web answer page. Out of scope: the countdown, hand-over, reassign and Possible duplicate actions (iteration 2, on
`main`).

## Decisions (user, 14/12)

| # | Question | Decided |
|---|----------|---------|
| WP18-1 | How many answer links? | Two: Solved and Not solved. No Reopen link (spec TR3, AC-016.1, 017.2; AC-019.1/019.4/019.5 removed) |
| WP18-2 | Who reopens an Issue T-Solve closed? | Jira (a person moves it out of Done). T-Solve only records it, hands it to a Resolver and publishes `IssueReopenedEvent` (TR6, AC-019.2, 019.6) |
| WP18-3 | When is the answer recorded? | When the page opens (one click), as Zendesk's "close my request" and JSM's CSAT stars do. The page's script calls the API, so a link preview that runs no script (Jira Smart Links) records nothing |
| WP18-4 | What does the page ask? | Solved: a thank-you and "If the problem comes back, contact your support team to reopen the issue.", no text box. Not solved: an optional one-line reason (≤ 500) (AC-017.3) |
| WP18-5 | Automatic comment text | `T-Solve suggestion:` + the suggestion + `This is an automatic reply from T-Solve. Did this solve your problem?` + links `Solved` · `Not solved` |
| WP18-6 | Reporter email for triage | Stored by the job (AC-011.12), null when Jira hides it |
| WP18-7 | Reporter silent | Unchanged: reminder, then Closed for no response when the Project turned automatic closing on (iteration 2) |

## Architecture Overview

```
jira-app "issue created" ─► IssueCreatedServiceImpl ─► suggestion_result (+ asked_before)  ─► suggestion job
suggestion job (SuggestionJobServiceImpl)
  ├─ ReporterEmailReader ── Jira /user ──► suggestion_result.reporter_email                 AC-011.12
  ├─ SuggestionSearch.suggest(projectId, issueKey, summary, description, askedBefore)       TP1
  │     └─ fillSuggestion(... confidence, classification, complexReason, duplicate, bestTicket)  AC-011.4
  └─ IssueAssistRouting.route(suggestionId)
        SIMPLE  ─► AutomaticCommentPosterImpl.post (tokens, comment, tsolve.assist, COMMENTED)  STORY-016
        COMPLEX ─► outcome NO_SUGGESTION / HANDED_TO_PERSON (+ IssueHandover, iteration 2)      AC-016.2

Reporter ─ link ─► web /answer/{token} (frontend feature issue-answer, PUBLIC route)
                    └─ POST /api/v1/issue-answers/{token}            ─► IssueAnswerServiceImpl.answer
                    └─ POST /api/v1/issue-answers/{token}/reason     ─► IssueAnswerServiceImpl.reason
                         SOLVED     → Jira transition to Done, SOLVED_AUTOMATICALLY, IssueClosedEvent  AC-017.1
                                      (failure → IssueHandover + PMs told, AC-017.6)
                         NOT_SOLVED → IssueHandover(HANDED_TO_PERSON, "REPORTER_NOT_SOLVED")         AC-017.2

jira-app "issue updated" ─► IssueStatusChanges.movedIntoDone / movedOutOfDone (tracker)
                                 movedIntoDone   → tokens expired (TR3)
                                 movedOutOfDone  → REOPENED + IssueHandover + IssueReopenedEvent    AC-019.2/3/6

triage ─► ReportedIssues (integration adapter over suggestion_result.reporter_email)          T7
```

- **One writer for outcome and timeline** stays `IssueAssistRecorder` (iteration 2). Recording COMMENTED starts the
  countdown; any other outcome stops it — so answering stops the countdown with no new code.
- **Jira first, then one transaction, then notifications**, as in iteration 2.
- **No ticket content in logs**: issue key, suggestion id, token kind, outcome, HTTP status, exception class. Never a
  token, an email, a reason text or a suggestion.

## Data Model

One changeset `084-tracker-issue-answers.sql` (author `tracker`; renumber to the next free number at merge),
forward-only, included in `db.changelog-master.xml`:

```sql
ALTER TABLE suggestion_result
    ADD COLUMN asked_before       BOOLEAN NOT NULL DEFAULT FALSE,   -- AC-011.8: label tsolve-asked
    ADD COLUMN reporter_email     VARCHAR(320),                     -- AC-011.12; NULL = hidden / unknown
    ADD COLUMN best_ticket_scope  VARCHAR(20),                      -- TP1 bestTicketScope
    ADD COLUMN answered_at        TIMESTAMPTZ,                      -- AC-017.1/017.2
    ADD COLUMN reason_at          TIMESTAMPTZ;                      -- AC-017.3: one reason only
-- reporter_answer keeps its values: SOLVED is stored as 'YES', NOT_SOLVED as 'NO' (ck_suggestion_answer unchanged),
-- because dashboard-audit (DashboardRepository, DA4) and triage (SuggestionResultRecord) already read YES / NO.
CREATE INDEX idx_suggestion_reporter_email ON suggestion_result (lower(reporter_email))
    WHERE reporter_email IS NOT NULL;

CREATE TABLE issue_answer_token (
    token_id       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    suggestion_id  UUID        NOT NULL REFERENCES suggestion_result (suggestion_id) ON DELETE CASCADE,
    kind           VARCHAR(12) NOT NULL,
    token_hash     CHAR(64)    NOT NULL,          -- SHA-256 hex of the raw token (AC-017.5)
    created_at     TIMESTAMPTZ NOT NULL,
    used_at        TIMESTAMPTZ,
    expired_at     TIMESTAMPTZ,
    CONSTRAINT ck_issue_answer_token_kind CHECK (kind IN ('SOLVED', 'NOT_SOLVED')),
    CONSTRAINT uq_issue_answer_token_hash UNIQUE (token_hash),
    CONSTRAINT uq_issue_answer_token_kind UNIQUE (suggestion_id, kind)
);
```

- `suggestion_result` keeps `confidence`, `classification`, `complex_reason`, `duplicate_issue_key`,
  `duplicate_similarity`, `best_ticket_id` from changeset 075 (OD10 (b)); this iteration writes them.
- `uq_issue_answer_token_kind`: one pair per Issue, so a rerun of the poster reuses nothing and creates nothing new
  (it never posts twice anyway, TR2). A token is *usable* when `used_at` and `expired_at` are null, the outcome is
  `WAITING_FOR_REPORTER`, and the Issue is not in the Done category in Jira (read at use time; WP18 E5).
- `SuggestionResult` maps the new columns read-only; changes go through conditional `@Modifying` updates, as in
  iteration 2.

## Components

### Job: new shape and storage (AC-011.4, 011.5, 011.8, 011.12; TP1, TP2)

- `IssueSuggestion(List<SuggestionSource> sources, String suggestedSolution, Double confidence, UUID bestTicketId,
  String bestTicketScope, SuggestionClassification classification, ComplexReason complexReason,
  PossibleDuplicate possibleDuplicate)`; enums `SuggestionClassification {SIMPLE, COMPLEX}`,
  `ComplexReason {ASSIST_OFF, BELOW_THRESHOLD, RESTRICTED_SOURCE, POSSIBLE_DUPLICATE, ASKED_BEFORE}`,
  record `PossibleDuplicate(String issueKey, double similarity)`. The old two-argument constructor stays
  (classification null) so triage's `SuggestionGenerator` keeps compiling until it moves.
- `SuggestionSearch` gains `default Optional<IssueSuggestion> suggest(UUID projectId, String issueKey, String summary,
  String description, boolean askedBefore)` → the three-argument method. The job calls the new one. Triage overrides
  it later (TP1); no triage file is edited here.
- `fillSuggestion` stores every field. A suggestion with `suggestedSolution` null but a classification (ASSIST_OFF,
  BELOW_THRESHOLD) stores the classification fields and posts nothing (AC-011.5, AC-016.2).
- **Classification null** (triage not moved yet): treated as SIMPLE when a suggested solution exists — today's
  behaviour (every suggestion gets a comment) — logged once per job at INFO. Decided in planning (builder check).
- `IssueCreatedServiceImpl`: the early return for `tsolve-asked` is removed; the row is stored with
  `asked_before = true` and suggested like any other (AC-011.8, changed 08/12, not yet in code).
- `ReporterEmailReader`: `TrackerIssueState.reporterAccountId` → `client.userEmail(account, accountId)`
  (`GET /rest/api/3/user?accountId=…`, field `emailAddress`); blank, 404, 403 or any failure → empty, the job goes on
  (AC-011.12). Run before `suggest`, only while `reporter_email` is null. The Jira App needs
  `read:email-address:jira` (the change already in the local `manifest.yml`; ship it with this card).
- `vn.tsolve.integration.ReportedIssuesAdapter implements triage.service.ReportedIssues`:
  `issueKeysReportedBy(email)` → keys whose `lower(reporter_email) = lower(:email)`; blank → empty.

### STORY-016: Automatic comment and the Complex path

`IssueAssistRouting.route(UUID suggestionId)` (called by the job after storing, replaces the direct
`SuggestionCommentService.post` call):

| Stored | Action |
|--------|--------|
| SIMPLE (or null classification with a suggestion) and not `asked_before` | `AutomaticCommentPoster.post(suggestionId)` |
| COMPLEX, ASSIST_OFF | outcome `NO_SUGGESTION`, no hand-over (AC-016.2) |
| COMPLEX, BELOW_THRESHOLD | outcome `NO_SUGGESTION`, `IssueHandover.handOver(key, null, "COMPLEX_BELOW_THRESHOLD")` |
| COMPLEX, ASKED_BEFORE / RESTRICTED_SOURCE / POSSIBLE_DUPLICATE | `handOver(key, HANDED_TO_PERSON, "COMPLEX_<REASON>")` |

A hand-over that throws `JiraUnavailableException` fails the job (retried, AC-011.6); the dedupe keys of iteration 2
keep a retry from recording twice.

`AutomaticCommentPosterImpl implements AutomaticCommentPoster` (the iteration-2 port; triage's dismiss path then uses
it with no change):
1. Row by id; already has `jira_comment_id` → return (AC-012.4).
2. `issueProperty(tsolve.assist)`; read failure → throw (job retries, AC-016.5); `commented` present → find the
   comment by prefix, store its id, record nothing new (AC-016.3, AC-012.5).
3. `AnswerTokens.issue(suggestionId)` → two raw tokens (32 random bytes, base64url), hashes stored in one
   transaction; an existing pair is replaced only while no comment exists (a crashed earlier run).
4. Post `AutomaticCommentText.paragraphs(suggestion, solvedUrl, notSolvedUrl)` with `customerVisible` on a
   `service_desk` project (AC-016.4, TR9); the links are ADF `link` marks on the words "Solved" and "Not solved".
5. Merge `commented: <ISO instant>` into `tsolve.assist` keeping other keys (write failure → throw, AC-016.5; the
   comment is then found by prefix on the retry).
6. `markCommented` + `IssueAssistRecorder.record(key, WAITING_FOR_REPORTER, null, COMMENTED)` (AC-016.6).

Answer URL: `<Workspace site origin>/answer/<token>`, the origin from `TSOLVE_SITE_ORIGIN_TEMPLATE` and the bound
Workspace's site name (`AnswerLinkBuilder`; a missing template → the job fails with a configuration error logged
once, nothing posted).

### STORY-017: answer API

Public endpoints (OpenAPI first, backend rule 8; `SecurityConfig` permits exactly
`POST /api/v1/issue-answers/*` and `/api/v1/issue-answers/*/reason`; the Workspace comes from the Host through the
platform tenant filter, AC-017.5; no CSRF token is needed because there is no session — the filter chain for these two
paths is stateless):

`POST /api/v1/issue-answers/{token}` → `IssueAnswerView {issueKey, summary, answer: SOLVED|NOT_SOLVED,
recorded: boolean, reasonAllowed: boolean, closed: boolean}` (`closed`: T-Solve closed it now, KAN-729):
1. Hash → token row (none → 404 MSG06). Raw token never logged; malformed (not 43 base64url chars) → 404.
2. Used or expired, or outcome ≠ WAITING_FOR_REPORTER → 200 with the earlier answer and `recorded=false`
   (AC-017.4).
3. Jira `issueState`: Done category → mark both tokens expired, `recorded=false` (TR3, E5). Unavailable → 503 MSG06,
   nothing recorded (the Reporter can open the link again).
4. Claim: conditional update `used_at = now WHERE used_at IS NULL AND expired_at IS NULL` on this token and
   `expired_at = now` on its sibling, in one transaction with `reporter_answer`, `answered_at` (two tabs at once →
   one wins, the other gets the earlier answer, E3).
5. **SOLVED** (AC-017.1): `doneTransition` (one allowed step or the reason there is none, TR12) + `transition`; success → one transaction: outcome SOLVED_AUTOMATICALLY,
   `closed_at`, events ANSWERED + CLOSED, publish `IssueClosedEvent(key, SOLVED_AUTOMATICALLY, bestTicketId)`.
   No allowed step or 4xx (KAN-729) → answer kept, `IssueHandover.handOver(key, SOLVED_AUTOMATICALLY,
   "SOLVED_CLOSE_FAILED", note)`: `closed_at` stays null, ACTION_FAILED with the reason, the Resolver and the PMs told
   (AC-017.6, AC-017.8); an assignee without a T-Solve account gets one internal comment (AC-017.9). When a person
   moves the Issue to Done, `movedIntoDone` sets `closed_at` once and publishes `IssueClosedEvent(key,
   SOLVED_AUTOMATICALLY, bestTicketId)` (AC-017.10). Jira unavailable, or a hand-over that cannot reach Jira is
   retried by a one-shot job `AnswerFollowUpJob(suggestionId)` (worker), so the Reporter still sees "thank you".
6. **NOT_SOLVED** (AC-017.2): event ANSWERED, then `handOver(key, HANDED_TO_PERSON, "REPORTER_NOT_SOLVED")`
   (stops the countdown through the recorder); Jira unavailable → the same follow-up job.

`POST /api/v1/issue-answers/{token}/reason` `{text}` (AC-017.3): token used, kind NOT_SOLVED, `reason_at` null
(conditional update) → strip, one line (newlines → space), 1..500 chars else 400 MSG01/MSG02; timeline event with
`text` (the ANSWERED event's sibling `ANSWERED` with reason `REPORTER_REASON` — the CHECK allows `text` only on
ANSWERED); Jira comment `Reporter's reason (via T-Solve): "<text>"`, customer-visible on a service project. SOLVED
token → 409 MSG06; second reason → 409 MSG06; Jira down → reason kept in the timeline, comment posted by the
follow-up job.

### Web answer page (frontend feature `issue-answer`)

Route `/answer/:token`, kind **PUBLIC** (reachable signed in or out, no AppShell). The page reads
the link with `GET` on mount and shows the Issue with one button ("Yes, close my issue" or "Send it to a person");
the click calls the answer endpoint (24/12), then it shows:
- SOLVED: issue key, summary, "Thank you. Your issue is closed." and the reopen line (WP18-4).
- NOT_SOLVED: "Your issue goes to a person on the team." + one-line input (maxLength 500) + "Send"; after send
  "Thanks, your reason was added." The input is shown only while `reasonAllowed`.
- `recorded=false`: "You already answered: <answer>.", or with no earlier answer "This link has expired. If you still need
  help, contact your support team to reopen the issue." (27/12) · 404: "This link is not valid." · 503: MSG06 with "Try the link again later."

`fe-foundation` has no PUBLIC route kind (`roles: Role[] | 'GUEST'`, GUEST redirects a signed-in user). Adding
`'PUBLIC'` to `FeatureRoute.roles` and its branch in `buildRoutes` is a **proposed shared change** for fe-foundation
(Task 46 waits for it); `feature-routes.ts` gets `...issueAnswerRoutes`. The tracker's `module.md` paths add
`frontend/src/features/issue-answer/**`.

### STORY-019 and TR3: status changes from Jira

`IssueStatusChanges` (tracker/service), called by `jira-app`'s `IssueUpdatedServiceImpl.receive` after it records the
status, with the Workspace bound, only for a status change (one line there; jira-app owner = Đặng Tấn Bình):
- `movedIntoDone(key, at)`: expire unused tokens of the Issue (TR3), then publish `IssueClosedEvent(key,
  CLOSED_IN_JIRA, null)` (AC-019.7, KAN-587) for every Issue, also one with no suggestion row and also when the token
  expiry fails. No outcome and no timeline event; the countdown's stop check already handles ISSUE_NOT_OPEN.
- `movedOutOfDone(key, at)` (AC-019.2, 019.3, 019.6): row by key; outcome must be SOLVED_AUTOMATICALLY or
  CLOSED_NO_RESPONSE and `at - closed_at ≤ Z` (`tracker.reopen-days`, env `TRACKER_REOPEN_DAYS`, default 7, calendar
  days) — else only publish `IssueReopenedEvent(key, false)` (AC-019.6, KAN-587; also with no suggestion row). Then `handOver(key, REOPENED, "REOPENED_IN_JIRA")` (keeps the assignee or assigns the
  default; the outcome REOPENED and event REOPENED recorded together, dedupe key `reopened:<closed_at>`), then
  publish `IssueReopenedEvent(key, reporter_answer == SOLVED)` after commit. A reopen within Z of a second close is a
  new reopen (the dedupe key carries `closed_at`).
- `IssueOutcome.CLOSED_IN_JIRA` is an event value only: `ck_suggestion_outcome` keeps refusing it in the database, the
  API enum `IssueAssistOutcome` does not list it, and triage's `outcome` filter still answers 400 MSG06 for it.
- Both events are published through `CountdownTransactions`, so the after-commit listeners run. A T-Solve close is
  followed by CLOSED_IN_JIRA for the same move; triage's update is idempotent and ticket-repository counts only
  SOLVED_AUTOMATICALLY.
- Errors never fail the jira-app webhook: logged with key and exception class; a Jira-unavailable hand-over is
  retried by the follow-up job.

### STORY-023: auto-assign by skill, urgency and workload (KAN-678, 27/12)

Order in `ResolverRecommender` (still read-only, still never throws; any failure → default Resolver path):

1. Candidates in the order they were added to T-Solve (`ProjectRolesRepository` orders by `created_at`, id). None → stop.
2. Skill: embedding → neighbours → their assignees. No Issue text or no neighbour → skill 0 for everyone, no failure.
3. `JiraClient.resolutionSlaField`: `GET /rest/api/3/field`, the field of type `sd-sla-field` named "Time to resolution".
   A refusal, an outage or no such field → go on without SLA (AC-023.17). The Jira App's `read:jira-work` covers the call.
4. `JiraClient.urgencyFields` (the Issue) and `JiraClient.openIssues` (replaces `openIssueCounts`): priority, `duedate`,
   and `ongoingCycle.breachTime.epochMillis` of the SLA field unless `ongoingCycle.paused`.
5. `UrgencyScale` turns them into a level and its source; on equal levels the source is SLA, then due date, then
   priority. Working hours are counted to at most 366 days ahead and once per deadline.
6. `ResolverRecommender.choose` applies AC-023.3, 023.4 and 023.14 on plain values.

Timeline: the `AUTO_ASSIGNED` reason is `<way>:<level>:<source>`, e.g. `SIMILAR_TICKETS:5:PRIORITY`; the web app turns the
way into text and does not show the code. Older events hold a number there.

Configuration: `TRACKER_AUTO_ASSIGN_URGENCY_WEIGHTS` (levels 1–4, default `0,0.01,0.03,0.2`) and
`TRACKER_AUTO_ASSIGN_DEADLINE_HOURS` (limits of levels 5, 4, 3 and 2, default `4,8,24,40`); wrong lists stop the start-up.
`TRACKER_AUTO_ASSIGN_LOAD_PENALTY` is removed. No table, endpoint or generated API changes.

## Ports and dependencies

| Need | Owner | Until it exists |
|------|-------|-----------------|
| `SuggestionSearch` 5-argument override with classification | triage (KAN-538 Task 7) | default method → old shape; null classification = SIMPLE |
| `ReportedIssues` (triage interface) | triage, on `main` | — (adapter here) |
| PUBLIC route kind | fe-foundation (proposed shared change) | Task 46 waits |
| `read:email-address:jira` scope | jira-app manifest | email stays null (AC-011.12 failure path) |
| `IssueHandover`, `IssueAssistRecorder`, `IssueAssistPorts`, `IssueClosedEvent` | tracker iteration 2, on `main` | — |

## Jira client additions

| Method | Jira call | Task |
|--------|-----------|------|
| `Optional<String> userEmail(account, accountId)` | `GET /rest/api/3/user?accountId=…` → `emailAddress` (blank → empty) | 40 |
| (reuse) `issueState`, `issueProperty`, `setIssueProperty`, `addComment(…, customerVisible)`, `findComment`, `doneTransition`, `transition` | iteration 2 | — |
| `addComment` with link marks | ADF paragraph with `marks: [{type: link, attrs: {href}}]`; `JiraClient.adf` gains a linked-text form | 43 |

## Key Decisions

| Decision | Choice | Alternatives | Rationale |
|----------|--------|--------------|-----------|
| Record on open | The page's script POSTs once on mount | GET with side effect; a confirm button | User decision WP18-3; a POST from script is not followed by Smart Links or most scanners; GET side effects are wrong HTTP |
| Token validity | Stored `used_at`/`expired_at` + outcome + a live Jira status read | Expire only by event | An Issue closed in Jira while the webhook was missed is still caught at use time |
| Answer follow-ups | One-shot worker job when Jira is down after the answer is recorded | Fail the request | The Reporter's click is never lost and the page still thanks them |
| SuggestionSearch change | Default 5-argument method, old record constructor kept | Change the signature and edit triage | No triage file edited (TP1); triage moves when its Task 7 lands |
| Reopen source | jira-app's existing "issue updated" webhook calls a tracker port | A new Forge trigger; polling | The webhook already carries the status change (KAN-371) |
| Reporter email | Jira `/user` `emailAddress` | `/user/email` (needs Atlassian approval) | Works with the scope alone; hidden emails are the accepted null case |

Decided in planning (builder check, inline):
- The stored `reporter_answer` stays `YES` (Solved) / `NO` (Not solved): dashboard-audit's suggestion accuracy and
  triage already read those two values; `AnswerKind` maps to them in one place.
- Null classification with a suggestion = SIMPLE (keeps today's behaviour until triage's Task 7).
- The reason is an ANSWERED event with reason code `REPORTER_REASON` and `text` (the CHECK allows text on ANSWERED only).
- Raw tokens: 32 random bytes from `SecureRandom`, base64url without padding (43 chars).
- The answer endpoints answer 404 MSG06 for a malformed token without a database read.
- Test names cite AC ids (`…_AC_017_1`) or rows (`…_E12`), as iterations 1–2.

## File Structure

```
backend/src/main/java/vn/tsolve/tracker/
├── controller/   IssueAnswerController
├── dto/          IssueSuggestion (+fields), SuggestionClassification, ComplexReason, PossibleDuplicate,
│                 IssueAnswerView, IssueAnswerReason, AnswerKind
├── entity/       SuggestionResult (+columns), IssueAnswerToken
├── event/        IssueReopenedEvent
├── repository/   SuggestionResultRepository (+updates), IssueAnswerTokenRepository
├── service/      SuggestionSearch (+default), IssueAnswerService, IssueStatusChanges
│   └── impl/     AutomaticCommentPosterImpl, AutomaticCommentText, AnswerTokens, AnswerLinkBuilder,
│                 IssueAssistRouting, ReporterEmailReader, IssueAnswerServiceImpl, AnswerFollowUpJob,
│                 IssueStatusChangesImpl, SuggestionJobServiceImpl (changed), IssueCreatedServiceImpl (changed)
└── client/       TicketTrackerClient, JiraClient (+userEmail, linked ADF)
backend/src/main/java/vn/tsolve/integration/ReportedIssuesAdapter.java
backend/src/main/java/vn/tsolve/common/security/SecurityConfig.java (two public paths)
backend/src/main/java/vn/tsolve/jiraapp/service/impl/IssueUpdatedServiceImpl.java (one call, jira-app)
backend/src/main/resources/db/changelog/changes/084-tracker-issue-answers.sql (+ master include)
frontend/openapi/tsolve-api.yaml (+ generated)
frontend/src/features/issue-answer/** (page, api hook, routes, tests)
jira-app/TSolve_JiraApp/manifest.yml (read:email-address:jira)
```

## Edge Cases & Risks

Dimensions analyzed: 1 User types, 2 Input extremes, 3 Timing, 4 Scale, 5 State transitions, 6 Environment,
7 Error cascades, 8 Authorization, 9 Data integrity, 10 Integration, 11 Compliance, 12 Business logic · Skipped: none.
Rows continue the master numbering (last: 107).

| # | Story | Dimension | Scenario | Severity | Expected behavior | Test task |
|---|-------|-----------|----------|----------|-------------------|-----------|
| 108 | STORY-017 | Integration | An email or chat scanner that runs scripts opens the Solved link | High | Recorded as Solved (accepted risk, WP18-3); the Issue can be reopened in Jira within Z and is recorded REOPENED with `wrongSuggestion` true | Tasks 44, 47 |
| 109 | STORY-017 | Timing | Reporter opens Solved and Not solved in two tabs at once | High | One claim wins; the other shows the earlier answer, records nothing | Task 44 |
| 110 | STORY-017 | State transitions | Link opened after the countdown closed the Issue, or after a person closed it in Jira | Medium | `recorded=false`, earlier state shown; tokens expired | Task 44 |
| 111 | STORY-017 | Error cascades | Jira down when Solved is opened (read) | High | 503 MSG06, nothing recorded; opening again works | Task 44 |
| 112 | STORY-017 | Error cascades | Answer recorded, then the Done transition or the hand-over fails | High | Answer kept; AC-017.6 hand-over; Jira-down → follow-up job; page still says thank you | Tasks 44, 45 |
| 113 | STORY-017 | Compliance | Token, email or reason text in a log, exception or URL query | Critical | Never: hashes stored, ids and kinds logged; the token is a path segment, not a query | Tasks 42, 44, 45 |
| 114 | STORY-017 | Authorization | A token of Workspace A sent to Workspace B's site | Critical | Not found in B's tenant database → 404 MSG06 (AC-017.5) | Task 44 |
| 115 | STORY-017 | Input extremes | Malformed, very long or URL-encoded token; reason empty, 501 chars, multi-line, HTML | Medium | 404 without a DB read; reason 400 / stripped to one line, stored as text, quoted as plain text in Jira | Tasks 44, 45 |
| 116 | STORY-017 | Business logic | Reason sent for a Solved token, or twice | Medium | 409 MSG06; one reason | Task 45 |
| 117 | STORY-016 | Data integrity | Database restored after the comment was posted | High | `tsolve.assist.commented` found → no second comment; comment id adopted (AC-016.3) | Task 43 |
| 118 | STORY-016 | Error cascades | Comment posted, property write fails | High | Job fails, retry finds the comment by prefix, records it, posts nothing | Task 43 |
| 119 | STORY-016 | Environment | `TSOLVE_SITE_ORIGIN_TEMPLATE` missing | Medium | Nothing posted, job fails with a config error logged once | Task 43 |
| 120 | STORY-016 | Business logic | Complex reasons, Assist off, asked before | High | Table of "STORY-016" above; ASSIST_OFF only records NO_SUGGESTION | Task 41 |
| 121 | STORY-011 | Integration | Triage still returns the old shape (null classification) | Medium | Treated as SIMPLE when a suggestion exists | Task 38 |
| 122 | STORY-011 | Compliance | Reporter email hidden by Jira privacy, or no reporter | Medium | Stored null, job continues, email never logged (AC-011.12) | Task 40 |
| 123 | STORY-019 | Timing | Issue moved out of Done 8 days after the close; moved out twice | Medium | Day 8: nothing recorded, "issue reopened" with `wrongSuggestion` false (AC-019.6); second move after a second close: a new reopen; same close twice: one | Task 47 |
| 124 | STORY-019 | State transitions | Issue closed by a person (outcome WAITING or HANDED) then reopened | Medium | Nothing recorded (not closed by T-Solve); "issue closed" (CLOSED_IN_JIRA), then "issue reopened" published (AC-019.6, AC-019.7) | Tasks 47, 50 |
| 125 | STORY-019 | Error cascades | Reopen hand-over meets Jira 503 inside the webhook | Medium | Webhook still 202; follow-up job retries | Task 47 |
| 126 | STORY-017 | Environment | Signed-in Workspace user opens the link | Low | PUBLIC route: page shows without redirect | Task 46 |
| 127 | STORY-019 | Error cascades | Token expiry fails while an Issue moves into Done | Medium | Logged; "issue closed" is still published | Task 50 |
| 128 | STORY-019 | Input extremes | `GET /issue-assist?outcome=CLOSED_IN_JIRA` | Medium | 400 MSG06, as for any unknown outcome | Task 50 |
| 129 | STORY-016 | Timing | The suggestion job runs after the Issue was closed (AI outage, retry) | High | No comment, no hand-over, outcome NO_SUGGESTION (BUG-637) | Task 51 |
| 130 | STORY-016 | Timing | The comment was posted but not recorded, and the Issue is Done at the retry | Medium | The comment is adopted as before: id, property and WAITING_FOR_REPORTER | Task 51 |
| 131 | STORY-020 | Timing | A Possible duplicate is dismissed on an Issue that is Done | Low | No comment; the stored outcome stays | Task 51 |

Risks: the PUBLIC route waits for fe-foundation; reporter emails stay null until the manifest scope ships and the
Jira App is upgraded on each site; until triage's Task 7, every suggestion is SIMPLE as today.

## Change 2026-12-27: My Tickets (STORY-024, TR11)

`MyTicketsController` → `MyTicketsService` → `TicketTrackerClient` (Jira, live). No table, no cache, no job.

| Step | List | Open the status list | Change the status |
|------|------|----------------------|-------------------|
| 1 | Linked Jira account (`ResolverJiraAccounts`), own Projects | Own Project of the key, else 403 | Same |
| 2 | One `POST /rest/api/3/search/jql`: `assignee`, `project in (…)`, `ORDER BY updated DESC`, `maxResults` 100 | `GET /issue/{key}`: assignee, else 409 MT_4 | Same |
| 3 | — | `GET /issue/{key}/transitions?expand=transitions.fields` | Same; id missing → MT_5, blocked → MT_3 |
| 4 | — | — | `POST` the transition once, read the issue, audit, tell `OwnStatusChangeListener` on a Done move |

| Decision | Chosen | Alternatives | Rationale |
|----------|--------|--------------|-----------|
| Where a status lives | Jira only, read live | A copy synced by webhook | No conflict to resolve; the Jira App's event covers only its own site events and leaves out T-Solve's own changes (`ignoreSelf`) |
| Following the workflow | The transitions Jira offers for the issue | Reading and evaluating the workflow scheme | Jira already applies conditions, and team-managed projects have no readable scheme |
| New status seen on screen | Poll every 60 s while visible, and Refresh | Push | One search per open screen; the review queue's real-time channel would need the status copy |
| Paging and filters (replaced on 27/12, see “Load more and filters”) | At most 100 issues, paged and filtered in the browser | Jira's page tokens | A token gives no total and no jump to a page. Ceiling: the 101st issue is reached by finishing others or in Jira |
| Move into or out of Done | jira-app's "issue updated" handling behind a tracker port | A second copy of the Draft rules | One set of Draft and reopen rules |
| Who made the change | The app in Jira, the person in the audit log | A Jira token per user (3LO) | No customer credential is stored (GBR-01, UC-59) |

Known limit: Jira checks workflow conditions for the T-Solve Jira App, not for the user. A condition such as "only the
assignee" can hide a transition the user would see in Jira, and a condition the app meets lets the assignee make a move
they could not make in Jira. A Workspace that needs the second case closed limits the app's role in its workflow.

Known limit: when Jira makes the move but its answer is lost (edge case 136), T-Solve answers 503 and writes no audit entry
and runs no Done handling for that move.

Edge cases (rows continue the numbering; last: 131):

| # | Story | Dimension | Scenario | Severity | Expected behavior | Test task |
|---|-------|-----------|----------|----------|-------------------|-----------|
| 132 | STORY-024 | Authorization | A user sends the key of a colleague's issue in the same Project | Critical | 409 MSG_NEW_MT_4, no transition | Task 55 |
| 133 | STORY-024 | Authorization | A key of a Jira project outside the own Projects | Critical | 403 MSG08, no Jira call | Task 55 |
| 134 | STORY-024 | Input extremes | A malformed key, account id or project key reaches JQL | Critical | Pattern checked first; nothing unquoted in JQL | Tasks 54, 55 |
| 135 | STORY-024 | Timing | Status or assignee changed in Jira while the list is open | High | Read again before the change: MT_4 or MT_5, list read again | Tasks 55, 57 |
| 136 | STORY-024 | Error cascades | Jira times out after it accepted the transition | High | 503, never sent twice; the next read shows the real status | Task 55 |
| 137 | STORY-024 | Error cascades | Status changed, then the second read, the audit or the Done handling fails | High | A failed second read answers with the transition's target status; the rest is logged; never reported as refused | Task 55 |
| 138 | STORY-024 | Business logic | Done move of an issue that has a Draft or a Ticket, or that T-Solve closed | High | jira-app AC-005.8 and AC-005.13 apply unchanged | Task 56 |
| 139 | STORY-024 | Scale | A user leaves the tab open all day | Medium | No poll while the tab is hidden | Task 57 |

### Change 2026-12-27: the link “Write the Solution” (AC-024.15 to AC-024.18)

| Decision | Chosen | Alternatives | Rationale |
|----------|--------|--------------|-----------|
| Which Drafts count | `SolutionDraftService.findOpenDrafts(creatorId)`, as the Draft reminder does | A new query for the listed keys | One meaning of "open Draft"; a user has few of them |
| How tracker reads them | Port `OwnOpenDrafts` in tracker, implemented in `jira-app` beside `OwnStatusChangeAdapter` | tracker calls `ticket` | `ticket` already depends on tracker, so a direct call makes a cycle |
| When the link appears after a change | `hasOpenDraft` in the answer to the change, read after the Done handling, which creates the Draft before it returns | Wait for the next read of the list | Report 3 shows the link at once, and the screen does not read the list again after a change |
| Done or not | The status Jira shows now, and the Done state recorded with the Draft | The recorded state only | An issue reopened in Jira while T-Solve missed the event shows no link |

No table, changeset or message: the link text is a fixed label from Report 3, section 3.5.

| # | Story | Dimension | Scenario | Severity | Expected behavior | Test task |
|---|-------|-----------|----------|----------|-------------------|-----------|
| 140 | STORY-024 | Authorization | A colleague has a Draft for an issue now assigned to the user | High | No link: only the user's own Drafts are read | Task 58 |
| 141 | STORY-024 | State | The Solution was submitted, so the issue has a ticket | Medium | No link | Task 58 |
| 142 | STORY-024 | Timing | The issue left Done, the Draft is kept (jira-app AC-005.9) | Medium | No link until it is in Done again | Tasks 58, 59 |
| 143 | STORY-024 | Error cascades | Reading the Drafts fails | High | The list and the changed status are still answered, without the link | Task 58 |

### Change 2026-12-27: Load more and filters (AC-024.19 to AC-024.24)

| Decision | Chosen | Alternatives | Rationale |
|----------|--------|--------------|-----------|
| Where a filter is applied | In the JQL: `project in (…)`, `status in (<ids>)` | In the browser, over the issues read | A filter must find an issue beyond the first 100 |
| How a status travels | Status ids, digits only; the screen groups the ids of one name | The name, escaped in the JQL | Team-managed projects have their own id for the same name; digits cannot break out of the JQL |
| Choices of the filters | Own Projects, and one `GET /project/{key}/statuses` per Project (`projectStatuses`, STORY-013), read once as the screen opens | The Projects and statuses of the issues read | The issues read do not show every Project and status |
| Name of a Project in the filter | The name an issue read before gave, else the Jira project key | One more Jira call per Project | T-Solve stores no Project name (FE-46) |
| Next part | Jira's `nextPageToken`, passed through and never stored | `startAt` | `/search/jql` has tokens only |
| Trust in the token | The search asks for `assignee` too, and the answer keeps only the user's issues in own Projects | Trust Jira to bind the token to the JQL | The token comes from the browser and its content is Jira's |
| Poll and Refresh | Every loaded part is read again in order, from the first | Only the first part | The rows shown must not keep an old status. Ceiling: 5 searches a minute per open screen, hence the limit of 500 |
| Rows after a change | The changed issue stays until the next read, also when it leaves the filter | Remove it at once | The user sees the result and the link to the Draft |

MSG_NEW_MT_6 (inline): “Showing your {count} most recently updated issues. Use the filters or open {tracker_name} to see the
others.” It must be added to Report 3, with the button “Load more”.

| # | Story | Dimension | Scenario | Severity | Expected behavior | Test task |
|---|-------|-----------|----------|----------|-------------------|-----------|
| 144 | STORY-024 | Authorization | A user sends a Project that is not theirs, or the token of another search | Critical | 403 MSG08; only own issues are returned | Task 60 |
| 145 | STORY-024 | Input extremes | A status id with letters or quotes, or a very long token | Critical | 400 MSG06, no Jira call | Task 60 |
| 146 | STORY-024 | Timing | An issue is updated between two parts and moves to the first one | High | It is listed once | Task 61 |
| 147 | STORY-024 | Error cascades | The statuses of one Project cannot be read | Medium | That Project has no statuses; the others work | Task 60 |
| 148 | STORY-024 | Error cascades | “Load more” fails | High | The issues stay, MSG06, the button works again | Task 61 |
| 149 | STORY-024 | State | The filter changes after several parts were loaded | High | Starts at the first 100 of the new filter, page 1 | Task 61 |
| 150 | STORY-024 | Scale | More than 500 matching issues | Medium | MSG_NEW_MT_6, no further read | Task 61 |
