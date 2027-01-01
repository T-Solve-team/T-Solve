---
module: tracker
date: 2026-12-14
iteration: 3
total_tasks: 14
owner: Dev
---

# Tasks: tracker — iteration 3 (KAN-543; plan WP-18 KAN-517)

Spec: `artifacts/03-modules/tracker/spec.md` · Design: `artifacts/04-plans/tracker/iteration-3/design.md`
(master: `artifacts/04-plans/tracker/design.md`). Base package `backend/src/main/java/vn/tsolve/tracker/` (below:
`tracker/`), tests in `backend/src/test/java/vn/tsolve/tracker/` (below: `test/tracker/`). Test first: each task
starts with failing tests whose names cite the AC id (`…_AC_017_1`) or the edge row (`…_E109`). Each task ends with
`mvn spotless:apply` and the targeted tests green; `mvn verify` runs on the PR's CI. Frontend task: `npm run
format:check`, `lint`, `typecheck`, `test`, `build`, and `generate:api` leaves no diff. One feature per commit, branch
`feat/KAN-543-tracker-issue-answers` (team rule `<type>/KAN-<n>-<module>-<desc>`).

Order: storage (37) → job shape (38–40) → routing and comment (41–43) → answer API (44–45) → page (46) →
reopen (47). Decisions WP18-1..7 (design, top) were taken by the user on 14/12.

## Task 37: Answer and reporter storage

**Story:** STORY-017, STORY-011
**Feature:** issue-answer-storage
**Description:** Changeset `084-tracker-issue-answers.sql` (design "Data Model"; renumber at merge) and its include.
`SuggestionResult` maps `asked_before`, `reporter_email`, `best_ticket_scope`, `answered_at`, `reason_at` read-only.
New `IssueAnswerToken` entity and repository (by hash; claim and expire-sibling conditional updates; expire all
unused of a suggestion). `SuggestionResultRepository` gains the conditional updates for the answer
(`reporter_answer`, `answered_at` where null), the reason (`reason_at` where null) and the reporter email (where null).
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/084-tracker-issue-answers.sql`, `tracker/entity/IssueAnswerToken.java`, `tracker/repository/IssueAnswerTokenRepository.java`, `tracker/dto/AnswerKind.java`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `tracker/entity/SuggestionResult.java`, `tracker/repository/SuggestionResultRepository.java`
- Test: `test/tracker/repository/IssueAnswerTokenRepositoryIT.java`, `test/tracker/repository/SuggestionResultRepositoryIT.java`
**Tests:** the changeset runs on a database holding YES/NO answers (kept; the CHECK is unchanged, Solved is stored
as YES and Not solved as NO, which dashboard-audit DA4 and triage read); token hash unique and one
pair per suggestion; claim succeeds once and expires the sibling (E109); cascade on suggestion delete; the answer,
reason and email updates change a row once.
**Dependencies:** none
**Estimated size:** small

---

## Task 38: The suggestion job stores the new shape

**Story:** STORY-011
**Feature:** suggestion-search-shape
**Description:** `IssueSuggestion` gains the TP1 fields (old two-argument constructor kept), enums
`SuggestionClassification`, `ComplexReason`, record `PossibleDuplicate`. `SuggestionSearch` gains the default
five-argument `suggest` (design). The job calls it with the issue key and `asked_before`, and `fillSuggestion` stores
every field, including a classification with no suggested solution. A null classification with a suggestion is
treated as SIMPLE (E121). `IssueClosedEvent.bestTicketId` is now filled (column written here).
**Files:**
- Modify: `tracker/dto/IssueSuggestion.java`, `tracker/service/SuggestionSearch.java`, `tracker/service/impl/SuggestionJobServiceImpl.java`, `tracker/repository/SuggestionResultRepository.java`
- Create: `tracker/dto/SuggestionClassification.java`, `tracker/dto/ComplexReason.java`, `tracker/dto/PossibleDuplicate.java`
- Test: `test/tracker/service/impl/SuggestionJobServiceImplTest.java`, `test/tracker/repository/SuggestionResultRepositoryIT.java`
**Tests:** AC-011.4 every field stored, nothing else changed; AC-011.5 no suggestion but a classification →
classification stored, no comment; the default method calls the old one (triage unchanged); E121 null classification
→ SIMPLE; AC-011.6/011.7 unchanged behaviour (existing tests stay green).
**Dependencies:** Task 37
**Estimated size:** medium

---

## Task 39: Issues from Ask T-Solve are suggested too

**Story:** STORY-011
**Feature:** asked-issue-suggested
**Description:** Remove the early return for `tsolve-asked` in `IssueCreatedServiceImpl`; store the row with
`asked_before = true` and enqueue the job like any other (AC-011.8, 08/12). The job passes `askedBefore` true;
routing (Task 41) never posts for it.
**Files:**
- Modify: `tracker/service/impl/IssueCreatedServiceImpl.java`, `tracker/entity/SuggestionResult.java` (constructor flag)
- Test: `test/tracker/service/impl/IssueCreatedServiceImplTest.java`
**Tests:** AC-011.8 a `tsolve-asked` issue is stored with the flag and one job; `tsolve-chatbot` and other labels
unchanged; AC-003.x tests stay green.
**Dependencies:** Task 37
**Estimated size:** small

---

## Task 40: Store the Reporter's email; ReportedIssues for triage

**Story:** STORY-011
**Feature:** reporter-email
**Description:** Client `userEmail(account, accountId)` (`GET /rest/api/3/user?accountId=…`, `emailAddress`; blank,
403, 404 → empty; 5xx → empty too, the email is optional). `ReporterEmailReader` in the job before `suggest`, only
while `reporter_email` is null (AC-011.12). `vn.tsolve.integration.ReportedIssuesAdapter implements
triage.service.ReportedIssues`. Add `read:email-address:jira` to `jira-app/TSolve_JiraApp/manifest.yml` (the
change already made locally) and note the app upgrade in the PR.
**Files:**
- Modify: `tracker/client/TicketTrackerClient.java`, `tracker/client/JiraClient.java`, `tracker/service/impl/SuggestionJobServiceImpl.java`, `jira-app/TSolve_JiraApp/manifest.yml`
- Create: `tracker/service/impl/ReporterEmailReader.java`, `backend/src/main/java/vn/tsolve/integration/ReportedIssuesAdapter.java`
- Test: `test/tracker/client/JiraClientUserEmailTest.java`, `test/tracker/service/impl/ReporterEmailReaderTest.java`, `backend/src/test/java/vn/tsolve/integration/ReportedIssuesAdapterTest.java`
**Tests:** AC-011.12 email stored once; hidden, no reporter, 403, 503 → null, job continues, no email in any log
(E122); adapter matches case-insensitively, blank → empty.
**Dependencies:** Task 37
**Estimated size:** small

---

## Task 41: Route a stored suggestion: Simple comment or Complex hand-over

**Story:** STORY-016
**Feature:** issue-assist-routing
**Description:** `IssueAssistRouting.route(suggestionId)` replaces the job's direct `SuggestionCommentService.post`
call, with the table of design "STORY-016" (ASSIST_OFF → NO_SUGGESTION only; BELOW_THRESHOLD → NO_SUGGESTION +
hand-over; other Complex reasons and asked-before → HANDED_TO_PERSON + hand-over; SIMPLE → `AutomaticCommentPoster`
through `IssueAssistPorts`). A hand-over's `JiraUnavailableException` fails the job.
**Files:**
- Create: `tracker/service/impl/IssueAssistRouting.java`
- Modify: `tracker/service/impl/SuggestionJobServiceImpl.java`
- Test: `test/tracker/service/impl/IssueAssistRoutingTest.java`
**Tests:** AC-016.2 each reason's outcome and hand-over (E120), ASSIST_OFF no hand-over; asked-before never posts
(AC-011.8); SIMPLE calls the poster once; hand-over Jira 503 → job fails, a retry records once (dedupe).
**Dependencies:** Tasks 38, 39
**Estimated size:** small

---

## Task 42: Answer tokens and links

**Story:** STORY-016, STORY-017
**Feature:** answer-tokens
**Description:** `AnswerTokens`: `issue(suggestionId)` → two raw tokens (32 bytes `SecureRandom`, base64url, no
padding), SHA-256 hashes stored in one transaction (replaced only while the row has no comment);
`find(rawToken)` → row by hash (malformed → empty, no DB read); `claim(token)` (used + sibling expired);
`expireAll(suggestionId)`. `AnswerLinkBuilder` → `<site origin>/answer/<token>` from `TSOLVE_SITE_ORIGIN_TEMPLATE`
and the bound Workspace's site name.
**Files:**
- Create: `tracker/service/impl/AnswerTokens.java`, `tracker/service/impl/AnswerLinkBuilder.java`
- Test: `test/tracker/service/impl/AnswerTokensTest.java`, `test/tracker/service/impl/AnswerLinkBuilderTest.java`
**Tests:** AC-017.5 only hashes stored, raw token never in a log or exception (E113); a token is 43 chars;
malformed/long tokens → empty without a repository call (E115); claim once; missing template → configuration error
(E119).
**Dependencies:** Task 37
**Estimated size:** small

---

## Task 43: Post the Automatic comment

**Story:** STORY-016
**Feature:** automatic-comment
**Description:** `AutomaticCommentPosterImpl implements AutomaticCommentPoster` (design steps 1–6) and
`AutomaticCommentText` (WP18-5 text; linked words via ADF link marks — `JiraClient` gains the linked-paragraph form).
Customer-visible on a `service_desk` project. Retire `Msg80`'s panel question (the prefix stays for `findComment`).
**Files:**
- Create: `tracker/service/impl/AutomaticCommentPosterImpl.java`, `tracker/service/impl/AutomaticCommentText.java`
- Modify: `tracker/client/TicketTrackerClient.java`, `tracker/client/JiraClient.java`, `tracker/service/impl/Msg80.java`
- Test: `test/tracker/service/impl/AutomaticCommentPosterImplTest.java`, `test/tracker/service/impl/AutomaticCommentTextTest.java`, `test/tracker/client/JiraClientLinkedCommentTest.java`
**Tests:** AC-016.1 two links in the comment, `commented` written; AC-016.3 property says commented → no post, id
adopted (E117); AC-016.4 customer-visible on JSM; AC-016.5 property read/write fails → exception, retry posts nothing
twice (E118); AC-016.6 WAITING_FOR_REPORTER + COMMENTED (countdown PENDING through the recorder); triage's dismiss
path now posts (iteration-2 test E84 end to end).
**Dependencies:** Tasks 41, 42
**Estimated size:** medium

---

## Task 44: Answer API: open a link

**Story:** STORY-017
**Feature:** answer-open
**Description:** OpenAPI path `POST /api/v1/issue-answers/{token}` → `IssueAnswerView` and `npm run generate:api`;
`SecurityConfig` permits it (stateless, no CSRF); `IssueAnswerController`; `IssueAnswerServiceImpl.answer` with design
steps 1–6 (SOLVED close and AC-017.6 failure path; NOT_SOLVED hand-over); `IssueAnswerService` interface;
`AnswerFollowUpJob` (worker, one-shot, `retries` default) for a hand-over or close that met Jira unavailable after
the answer was recorded.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml` (+ generated), `backend/src/main/java/vn/tsolve/common/security/SecurityConfig.java`
- Create: `tracker/controller/IssueAnswerController.java`, `tracker/service/IssueAnswerService.java`, `tracker/service/impl/IssueAnswerServiceImpl.java`, `tracker/service/impl/AnswerFollowUpJob.java`, `tracker/dto/IssueAnswerView.java`
- Test: `test/tracker/service/impl/IssueAnswerServiceImplTest.java`, `test/tracker/controller/IssueAnswerControllerTest.java`, `test/tracker/IssueAnswerSecurityIT.java`
**Tests:** AC-017.1 Solved → Done transition, SOLVED_AUTOMATICALLY, ANSWERED + CLOSED, `IssueClosedEvent` with
`bestTicketId` once after commit; AC-017.2 Not solved → HANDED_TO_PERSON, countdown stopped, hand-over; AC-017.4 used,
expired, unknown → earlier answer / 404 MSG06, nothing recorded (E110); E109 two tabs; E111 Jira read 503 → 503,
nothing recorded; AC-017.6 no Done transition / 403 → answer kept, hand-over, PMs told; Jira 503 after the claim →
follow-up job (E112); AC-017.5 a token of another Workspace → 404 (E114), no session needed, no token in logs.
**Dependencies:** Tasks 42, 43
**Estimated size:** large

---

## Task 45: Answer API: the Not solved reason

**Story:** STORY-017
**Feature:** answer-reason
**Description:** OpenAPI path `POST /api/v1/issue-answers/{token}/reason` `{text}` → 204; `IssueAnswerServiceImpl.reason`
(design); Jira comment `Reporter's reason (via T-Solve): "<text>"`, customer-visible on JSM; Jira down → reason kept
on the timeline, comment by the follow-up job.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml` (+ generated), `tracker/controller/IssueAnswerController.java`, `tracker/service/IssueAnswerService.java`, `tracker/service/impl/IssueAnswerServiceImpl.java`, `tracker/service/impl/AnswerFollowUpJob.java`
- Create: `tracker/dto/IssueAnswerReason.java`
- Test: `test/tracker/service/impl/IssueAnswerReasonTest.java`, `test/tracker/controller/IssueAnswerControllerTest.java`
**Tests:** AC-017.3 reason stored once on the timeline (`text` on ANSWERED, reason `REPORTER_REASON`) and posted;
Solved token or a second reason → 409 MSG06 (E116); empty / 501 chars → 400; multi-line → one line; HTML stays text
(E115); AC-021.7 reason text never logged.
**Dependencies:** Task 44
**Estimated size:** small

---

## Task 46: The web answer page

**Story:** STORY-017
**Feature:** answer-page
**Description:** Frontend feature `frontend/src/features/issue-answer/`: route `/answer/:token` of kind PUBLIC, page
that posts once on mount and shows the SOLVED, NOT_SOLVED (with the reason box), already-answered, 404 and 503 states
of design "Web answer page"; MSW handlers and tests. Register `issueAnswerRoutes` in `feature-routes.ts`. Add
`frontend/src/features/issue-answer/**` to the tracker's `module.md` paths. **Waits for** the fe-foundation PUBLIC
route kind (proposed shared change in the PR; Change Mode there first).
**Files:**
- Create: `frontend/src/features/issue-answer/{index.ts,routes.ts,pages/AnswerPage.tsx,pages/AnswerPage.test.tsx,mocks/handlers.ts}`
- Modify: `frontend/src/app/router/feature-routes.ts`, `harnessclaude/artifacts/03-modules/tracker/module.md`
- Test: `frontend/src/features/issue-answer/pages/AnswerPage.test.tsx`
**Tests:** AC-017.3 Solved shows thanks + reopen line, no input; Not solved shows the input (≤ 500), sends once,
then the thank-you; `recorded=false` shows the earlier answer; 404 / 503 show MSG06; the POST runs once per mount
(StrictMode double effect guarded); signed-in user is not redirected (E126).
**Dependencies:** Tasks 44, 45; fe-foundation PUBLIC route kind
**Estimated size:** medium

---

## Task 47: Record a reopen from Jira; expire tokens on Done

**Story:** STORY-019
**Feature:** issue-reopen-recorded
**Description:** `IssueStatusChanges` + impl (design "STORY-019 and TR3"): `movedIntoDone` expires unused tokens;
`movedOutOfDone` checks outcome and Z (`tracker.reopen-days`, `TRACKER_REOPEN_DAYS`, default 7; add to
`application.yml` and `.env.example`), hands over with REOPENED, publishes `IssueReopenedEvent(issueKey,
wrongSuggestion)` after commit. `jira-app`'s `IssueUpdatedServiceImpl.receive` calls it after recording the status
(one call, never throws into the webhook). Tell Hải Anh (triage KAN-538) when it lands.
**Files:**
- Create: `tracker/service/IssueStatusChanges.java`, `tracker/service/impl/IssueStatusChangesImpl.java`, `tracker/event/IssueReopenedEvent.java`
- Modify: `backend/src/main/java/vn/tsolve/jiraapp/service/impl/IssueUpdatedServiceImpl.java`, `backend/src/main/resources/application.yml`, `.env.example`
- Test: `test/tracker/service/impl/IssueStatusChangesImplTest.java`, `backend/src/test/java/vn/tsolve/jiraapp/service/impl/IssueUpdatedServiceImplTest.java`
**Tests:** AC-019.2 within Z after a T-Solve close → REOPENED, hand-over, no Jira transition; AC-019.3 `wrongSuggestion`
true only after SOLVED; AC-019.6 after Z, closed by a person, already REOPENED → nothing (E123, E124); a second close
and reopen → a new reopen; hand-over Jira 503 → webhook still 202, follow-up job (E125); TR3 move into Done expires
tokens; jira-app's existing AC-005.x tests stay green.
**Dependencies:** Tasks 37, 44 (follow-up job)
**Estimated size:** medium

---

## Task 48: Jira reads for auto-assign

**Story:** STORY-023
**Feature:** auto-assign-jira-reads
**Description:** Two reads on `TicketTrackerClient` / `JiraClient`, both one `POST /rest/api/3/search/jql` call with
`fields=assignee`, the gateway Bearer auth and timeouts of AC-013.10, persisting nothing:
`Map<String, String> assignees(JiraAccount, Collection<String> issueKeys)` (JQL `key in (...)`, issue key → assignee
accountId, unassigned keys left out; at most 20 keys) and
`Map<String, Integer> openIssueCounts(JiraAccount, String projectKey, Collection<String> accountIds)` (JQL
`project = X AND assignee in (...) AND statusCategory != Done`, counted per assignee, at most 5 pages of 100).
Empty input → empty map, no call. Errors map to the existing `JiraRejectedException` / `JiraUnavailableException`.
**Files:**
- Modify: `tracker/client/TicketTrackerClient.java`, `tracker/client/JiraClient.java`
- Test: `test/tracker/client/JiraClientTest.java`
**Tests:** AC-023.2 one call each, JQL quoted (keys and accountIds validated against `[A-Za-z0-9:_-]+`, others
dropped), Bearer header; unassigned issue omitted; empty input makes no call; 5xx → unavailable, 4xx → rejected.
**Dependencies:** none
**Estimated size:** small

---

## Task 49: Recommend and assign a Resolver in the hand-over

**Story:** STORY-023, STORY-021
**Feature:** auto-assign-handover
**Description:** `ResolverRecommender` (package-private service in `tracker/service/impl`): embeds the Issue's summary
and description (`EmbeddingClient`), calls `SolutionRetrieval.nearestInProjectDepartment(projectId, vector,
minSimilarity, 20)`, keeps neighbours of the same Project whose ticket has a Jira Ticket ID (look up
`source_ticket_id` by ticket id through the `ticket` repository read already used by tracker, else a new
`TicketRepository` projection), reads their assignees (Task 48), maps accountIds to users with
`JiraAccountLinkLookup`, keeps candidates from `ProjectResolvers` that are Active and linked, reads open counts
(Task 48), scores (pure static method `score(...)`, ties per AC-023.4) and returns `Optional<Recommendation(userId,
jiraAccountId, score)>`. Any exception → empty + one warn log (issue key, error type). `IssueHandoverImpl.handOver`
calls it when the current assignee is blank and auto-assign is on, before the default Resolver; assigns, records
the Resolver, adds timeline event `AUTO_ASSIGNED` (new `TimelineEventType`; reason = score `%.2f`) and
HANDED_OVER, notifies; a Jira refusal reuses the AC-021.5 path. Config `tracker.auto-assign.{enabled,min-similarity,
min-score,load-penalty}` ← `TRACKER_AUTO_ASSIGN_ENABLED` (false), `..._MIN_SIMILARITY` (0.5), `..._MIN_SCORE` (1.0),
`..._LOAD_PENALTY` (0.1) in `application.yml` and `.env.example`. Check whether `issue_assist_event.event_type` has a
DB check constraint; if so add a Liquibase changeset allowing `AUTO_ASSIGNED`.
**Files:**
- Create: `tracker/service/impl/ResolverRecommender.java`, `tracker/dto/Recommendation.java`
- Modify: `tracker/service/impl/IssueHandoverImpl.java`, `tracker/dto/TimelineEventType.java`, `backend/src/main/resources/application.yml`, `.env.example`, `frontend/openapi/tsolve-api.yaml` (timeline event enum, if exposed)
- Test: `test/tracker/service/impl/ResolverRecommenderTest.java`, `test/tracker/service/impl/IssueHandoverImplTest.java`
**Tests:** AC-023.1 runs only with no assignee; AC-023.3 best ≥ min → assign, AUTO_ASSIGNED with 2-decimal score;
AC-023.4 ties by open count then top similarity; AC-023.5 below min / no neighbour / no candidate → default path,
no AUTO_ASSIGNED; AC-023.6 embedding, retrieval, each Jira read failing → default path, log has no content;
AC-023.7 Jira 400 on assign → AC-021.5 behaviour; AC-023.8 disabled → no embedding/retrieval/Jira search calls;
AC-023.9 timeline, notice and logs carry no neighbour id/title; inactive or unlinked Resolver never picked;
neighbour from another Project or a MANUAL ticket ignored; AC-021.1 order assignee → recommended → default; existing
AC-021.x tests stay green.
**Dependencies:** Task 48
**Estimated size:** medium

---

## Task 50: Publish "issue closed" and "issue reopened" for every move into or out of Done

**Story:** STORY-019
**Feature:** jira-done-events
**Description:** KAN-587, open point A4. New value `IssueOutcome.CLOSED_IN_JIRA`, used only in `IssueClosedEvent`.
`movedIntoDone` expires the tokens as today, then publishes `IssueClosedEvent(key, CLOSED_IN_JIRA, null)` whether or
not the Issue has a suggestion row and even if the expiry failed. `movedOutOfDone` publishes
`IssueReopenedEvent(key, false)` in every case AC-019.2 does not handle. Both go through `CountdownTransactions`.
Nothing is stored. Triage's `outcomeFilter` keeps refusing the new value (quick change: triage is `completed` and no
triage criterion changes).
**Files:**
- Modify: `tracker/dto/IssueOutcome.java`, `tracker/service/IssueStatusChanges.java` (Javadoc), `tracker/service/impl/IssueStatusChangesImpl.java`, `tracker/event/IssueClosedEvent.java`, `tracker/event/IssueReopenedEvent.java` (Javadoc), `backend/src/main/java/vn/tsolve/triage/service/impl/IssueAssistServiceImpl.java`
- Test: `test/tracker/service/impl/IssueStatusChangesImplTest.java`, `backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java`
**Tests:** AC-019.7 with a row, with no row, and after a failed expiry (E127), no recorder or hand-over call; AC-019.6
after Z, not closed by T-Solve, already REOPENED, no row → event with `false`, nothing recorded; AC-019.2/019.3 publish
exactly one event; a Jira-unavailable hand-over publishes nothing until the follow-up (E125); the filter answers 400
MSG06 (E128).
**Dependencies:** Task 47
## Task 50: Issue history for the dashboard

**Story:** STORY-022
**Feature:** issue-history
**Jira:** KAN-544
**Description:** AC-022.1–AC-022.3. `TicketTrackerClient.issuesSince` reads one page (100) of `POST /rest/api/3/search/jql`;
`TrackerIssueHistoryImpl` reads at most 50 pages, keeps each issue once and checks `since` exactly, because JQL reads a
time in the Jira user's own zone (the search starts 14 hours earlier). Issues whose status category changed since then
are read too: that is the resolved time when Jira has no resolution date, and how a reopened issue loses it
(dashboard-audit AC-007.4). `integration.DashboardIssueHistoryAdapter` serves the dashboard's port.
**Files:**
- Create: `tracker/service/TrackerIssueHistory.java`, `tracker/service/impl/TrackerIssueHistoryImpl.java`, `tracker/dto/TrackerIssueRecord.java`, `tracker/dto/TrackerIssueRecordPage.java`, `tracker/exception/TrackerUnavailableException.java`, `backend/src/main/java/vn/tsolve/integration/DashboardIssueHistoryAdapter.java`
- Modify: `tracker/client/TicketTrackerClient.java`, `tracker/client/JiraClient.java`
- Test: `test/tracker/client/JiraClientIssueHistoryTest.java`, `test/tracker/service/impl/TrackerIssueHistoryImplTest.java`, `backend/src/test/java/vn/tsolve/integration/DashboardIssueHistoryAdapterTest.java`
**Dependencies:** none
**Estimated size:** small

## Task 51: Say nothing on an Issue that is already Done

**Story:** STORY-016
**Feature:** closed-issue-no-answer
**Jira:** KAN-640 (BUG-637)
**Description:** AC-016.7. `AutomaticCommentPosterImpl` already reads the Issue before it posts; when no earlier comment
exists and the status category is Done it posts nothing, issues no answer token and records NO_SUGGESTION if the row has
no outcome. That covers the suggestion job and the dismissal of a Possible duplicate. `IssueAssistRouting` asks
`IssueStatusChangesImpl.isDoneInJira` before it hands a Complex Issue over, except for ASSIST_OFF, which is
NO_SUGGESTION anyway. `IssueHandoverImpl` does not change: a reopen or a "Not solved" answer must still be handed over.
**Files:**
- Modify: `tracker/service/impl/AutomaticCommentPosterImpl.java`, `tracker/service/impl/IssueAssistRouting.java`, `tracker/service/impl/IssueStatusChangesImpl.java` (visibility of `isDoneInJira`)
- Test: `test/tracker/service/impl/AutomaticCommentPosterImplTest.java`, `test/tracker/service/impl/IssueAssistRoutingTest.java`
**Tests:** AC-016.7 for a Simple Issue, for each Complex reason, for a stored outcome, for an earlier comment (E130), and
for Jira unavailable.
**Dependencies:** Task 50
**Estimated size:** small

## Task 52: Auto-assign by skill, urgency and workload

**Story:** STORY-023
**Feature:** auto-assign-urgency
**Jira:** KAN-678
**Description:** AC-023.1 to AC-023.15 and AC-023.17, as the design section "auto-assign by skill, urgency and workload".
**Files:**
- Create: `tracker/service/impl/UrgencyScale.java`, `tracker/dto/TrackerUrgencyFields.java`, `tracker/dto/Urgency.java`
- Modify: `tracker/service/impl/ResolverRecommender.java`, `tracker/service/impl/IssueHandoverImpl.java`, `tracker/dto/Recommendation.java`, `tracker/client/TicketTrackerClient.java`, `tracker/client/JiraClient.java`, `backend/src/main/java/vn/tsolve/identity/repository/ProjectRolesRepository.java`, `application.yml`, `.env.example`, `infra/compose.staging.yml`
- Test: `UrgencyScaleTest`, `ResolverRecommenderTest`, `IssueHandoverImplTest`, `JiraClientAutoAssignTest`
**Dependencies:** Task 49
**Estimated size:** medium

## Task 53: Show why an Issue was auto-assigned

**Story:** STORY-023
**Feature:** auto-assign-timeline
**Jira:** KAN-678
**Description:** AC-023.16 on the Issue Assist timeline (web).
**Files:**
- Modify: `frontend/src/features/triage/lib/issue-assist-labels.ts`, `frontend/src/features/triage/components/IssueAssistDetail.tsx`
- Test: `frontend/src/features/triage/pages/IssueAssistPage.test.tsx`
**Dependencies:** Task 52
**Estimated size:** small

## Task 54: Jira reads for My Tickets

**Story:** STORY-024
**Feature:** my-tickets-jira-reads
**Jira:** KAN-674
**Description:** AC-024.1, AC-024.2, AC-024.5, AC-024.10. `TicketTrackerClient` gains the assigned-issue search and the
transitions of an issue with their required fields; `transition` exists and is reused.
**Files:**
- Modify: `tracker/client/TicketTrackerClient.java`, `tracker/client/JiraClient.java`
- Create: `tracker/dto/TrackerAssignedIssues.java`, `tracker/dto/TrackerIssueStatus.java`, `tracker/dto/TrackerTransition.java`
- Test: `test/tracker/client/JiraClientMyTicketsTest.java`
**Dependencies:** none
**Estimated size:** small

## Task 55: My Tickets service and endpoints

**Story:** STORY-024
**Feature:** my-tickets-api
**Jira:** KAN-674
**Description:** AC-024.1 to AC-024.11, AC-024.14. The three endpoints go into `frontend/openapi/tsolve-api.yaml` first.
A new `AuditAction` value needs a changeset like `095-audit-solution-submitted.sql`.
**Files:**
- Create: `tracker/controller/MyTicketsController.java`, `tracker/service/MyTicketsService.java`, `tracker/service/impl/MyTicketsServiceImpl.java`, `tracker/service/OwnStatusChangeListener.java`, their DTOs, the audit changeset
- Modify: `frontend/openapi/tsolve-api.yaml`, `common/audit/AuditAction.java`, `project` (own Projects of a user)
- Test: `test/tracker/service/impl/MyTicketsServiceImplTest.java`, `test/tracker/controller/MyTicketsControllerTest.java`
**Dependencies:** Task 54
**Estimated size:** medium

## Task 56: A Done move from My Tickets acts like one made in Jira

**Story:** STORY-024
**Feature:** my-tickets-done-move
**Jira:** KAN-674
**Description:** AC-024.12. `OwnStatusChangeAdapter` implements `OwnStatusChangeListener` and hands the move to
`IssueUpdatedService.receive` as the event Jira would send, so `IssueUpdatedServiceImpl` does not change.
**Files:**
- Create: `jiraapp/service/impl/OwnStatusChangeAdapter.java`
- Test: `test/jiraapp/service/impl/OwnStatusChangeAdapterTest.java`
**Dependencies:** Task 55
**Estimated size:** small

## Task 57: The My Tickets screen

**Story:** STORY-024
**Feature:** my-tickets-screen
**Jira:** KAN-674
**Description:** AC-024.3, AC-024.8, AC-024.9, AC-024.13. Feature `my-tickets`, route `/my-tickets`, menu item for Ticket
Resolvers and Project Managers, the five messages, the new action type on the Audit Log.
**Files:**
- Create: `frontend/src/features/my-tickets/**`
- Modify: `frontend/src/app/layout/menu-config.ts`, `frontend/src/shared/routing`, the message catalog, the generated API
- Test: `frontend/src/features/my-tickets/**/*.test.tsx`
**Dependencies:** Task 55
**Estimated size:** medium

## Task 58: My Tickets says which issues have an open Draft

**Story:** STORY-024
**Feature:** my-tickets-open-draft-api
**Jira:** KAN-674
**Description:** AC-024.15, AC-024.16, AC-024.18. `hasOpenDraft` goes into `frontend/openapi/tsolve-api.yaml` first (`MyTicket`
and `ChangedMyTicketStatus`, required), then the generated client, the service and the adapter. The Drafts are read only when
a listed issue, or the changed one, is in Done. The mocks and test data of `my-tickets` get the new field, so that the
frontend still type-checks.
**Files:**
- Create: `tracker/service/OwnOpenDrafts.java`, `jiraapp/service/impl/OwnOpenDraftsAdapter.java`
- Modify: `frontend/openapi/tsolve-api.yaml`, the generated API, `tracker/dto/MyTicketsResponse.java`, `tracker/dto/ChangedMyTicketStatus.java`, `tracker/service/impl/MyTicketsServiceImpl.java`, `frontend/src/features/my-tickets/mocks/**`
- Test: `test/tracker/service/impl/MyTicketsServiceImplTest.java`, `test/tracker/controller/MyTicketsControllerTest.java`, `test/jiraapp/service/impl/OwnOpenDraftsAdapterTest.java`
**Dependencies:** Task 57
**Estimated size:** small

## Task 59: The link "Write the Solution" on My Tickets

**Story:** STORY-024
**Feature:** my-tickets-write-solution-link
**Jira:** KAN-674
**Description:** AC-024.17. The link stands under the status of the issue and opens its `url` in a new tab. After a change the
cached lists take `hasOpenDraft` from the answer, as they take the status.
**Files:**
- Modify: `frontend/src/features/my-tickets/components/MyTicketStatusCell.tsx`, `frontend/src/features/my-tickets/hooks/useMyTicketStatusChange.ts`
- Test: `frontend/src/features/my-tickets/pages/MyTicketsPage.test.tsx`
**Dependencies:** Task 58
**Estimated size:** small

## Task 60: Filters and next parts of My Tickets in the API

**Story:** STORY-024
**Feature:** my-tickets-filters-api
**Jira:** KAN-674
**Description:** AC-024.1, AC-024.2, AC-024.19 to AC-024.21, AC-024.24. `frontend/openapi/tsolve-api.yaml` first, then the
generated client. `truncated` is removed, so the screen and its mocks change just enough to compile.
**Files:**
- Create: `tracker/dto/MyTicketFilters.java`
- Modify: `frontend/openapi/tsolve-api.yaml`, the generated API, `tracker/client/TicketTrackerClient.java`, `tracker/client/JiraClient.java`, `tracker/dto/TrackerAssignedIssues.java`, `tracker/dto/MyTicketsResponse.java`, `tracker/controller/MyTicketsController.java`, `tracker/service/MyTicketsService.java`, `tracker/service/impl/MyTicketsServiceImpl.java`, `frontend/src/features/my-tickets/mocks/**`
- Test: `test/tracker/client/JiraClientMyTicketsTest.java`, `test/tracker/service/impl/MyTicketsServiceImplTest.java`, `test/tracker/controller/MyTicketsControllerTest.java`
**Dependencies:** Task 59
**Estimated size:** medium

## Task 61: Load more and filters on the My Tickets screen

**Story:** STORY-024
**Feature:** my-tickets-load-more-screen
**Jira:** KAN-674
**Description:** AC-024.13, AC-024.20, AC-024.22, AC-024.23. The list becomes an infinite query of at most 5 parts; a status change
is written into every loaded part.
**Files:**
- Modify: `frontend/src/features/my-tickets/hooks/**`, `frontend/src/features/my-tickets/pages/MyTicketsPage.tsx`, the message catalog
- Test: `frontend/src/features/my-tickets/pages/MyTicketsPage.test.tsx`
**Dependencies:** Task 60
**Estimated size:** medium

## Task 62: Read a Jira project's issue types (KAN-730)

**Story:** STORY-013
**Feature:** project-issue-types-read
**Description:** AC-013.14, AC-013.15.
**Files:**
- Create: `tracker/dto/IssueTypeRef.java`, `tracker/dto/TrackerIssueType.java`, `tracker/dto/TrackerIssueTypes.java`
- Modify: `tracker/client/{TicketTrackerClient,JiraClient}.java`, `tracker/service/TrackerProjectService.java` and its implementation
- Test: `test/tracker/client/JiraClientIssueTypesTest.java`, `test/tracker/service/impl/TrackerProjectIssueTypesTest.java`
**Dependencies:** none
**Estimated size:** small

## Task 63: Skip a new issue of an unsupported type (KAN-730)

**Story:** STORY-003
**Feature:** unsupported-issue-types
**Description:** AC-003.1, AC-003.10 to AC-003.12: the Jira App sends the type, the tracker stores nothing when the Project does not support it.
**Files:**
- Create: `tracker/service/IssueTypeSettings.java`
- Modify: `tracker/dto/IssueCreatedPayload.java`, `tracker/service/impl/IssueCreatedServiceImpl.java`, `frontend/openapi/tsolve-api.yaml`, `jira-app/TSolve_JiraApp/src/issueCreated.js`
- Test: `IssueCreatedServiceImplTest.java`, `issueCreated.test.js`
**Dependencies:** Task 62, project-integration Task 33
**Estimated size:** small
