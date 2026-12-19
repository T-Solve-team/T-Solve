---
module: ticket-review
date: 2026-11-01
total_tasks: 31
owner: Dev
---

# Tasks: ticket-review — iteration 1

Spec: artifacts/03-modules/ticket-review/spec.md
Master: artifacts/04-plans/ticket-review/design.md

## Task 1: Complete UUID review queue and atomic mock decisions

**Story:** STORY-001, STORY-002, STORY-003, STORY-004, STORY-005
**Feature:** review-queue-decisions
**Description:** Follow the master's Task 1. Update OpenAPI first, generate UUID client/types, extend feature-owned mock records/history with atomic guarded decisions and proposed detail query, complete queue selection/popups and stale/error recovery. Preserve Department filtering, existing polling and unrelated contracts. Detail UI callers wait for Task 2.
**Files:** frontend/openapi/tsolve-api.yaml; generated API output; frontend/src/features/review/components/**, hooks/**, mocks/**, pages/ReviewQueuePage* and their module-owned tests; docs/bug-log.md for reproduced defects.
**Dependencies:** Spec approved, master design and iteration grouping approved; module planned through sdd.ts.
**Estimated size:** medium–large vertical slice.
**Verification:** Master risks R1–R12 for queue/contracts; named AC-001–005 tests; focused then full frontend tests, format/lint/typecheck/build, repeat generation with no additional generated diff. Browser-check queue, filters/history, cross-page/Select all, single/bulk Approve and both popup flows, cancellation/error/retry at 1366 × 768. Report partial detail scope honestly. Ask for this feature's commit agreement before Task 2.

## Task 2: Add Ticket Detail review controls and read-only content

**Story:** STORY-002, STORY-003, STORY-004, STORY-005, STORY-006
**Feature:** review-ticket-detail
**Description:** Follow the master's Task 2. Implement the scoped read-only detail/actions in review and expose them via its barrel to the existing Ticket Detail placeholder. Wire Task 1 hooks, source/status/Project/author restrictions, safe Evidence references and stale/error recovery.
**Files:** frontend/src/features/review/components/**, hooks/**, index.ts and module-owned tests; frontend/src/features/tickets/pages/TicketDetailPage.tsx and a scoped CSS module only if needed; API proposal/generated output if a contract adjustment is demonstrated; docs/bug-log.md for defects.
**Dependencies:** Task 1 verified and committed with user agreement.
**Estimated size:** medium.
**Verification:** Master risks R1 and R5–R12; AC-006.1–006.6 and detail callers of earlier stories; full frontend checks, 31/31 criterion trace, deterministic generation and browser/narrow-width/keyboard inspection. No backend or real Jira/audit claims. User commit checkpoint applies; push/PR only if requested.

## Task 3: KAN-158 Expired Tickets and mock send-back

**Story:** STORY-007
**Feature:** expired-tickets
**Description:** Implement the KAN-158 extension in the master and iteration design. Generate the proposed contract, add guarded expiry fixtures/list/ids/send-back handlers, complete the existing page and reuse Ticket Detail navigation. Deliver one independently reviewable feature on feat/KAN-158-review-expired-tickets based on the authorized KAN-24 dependency.
**Files:** frontend/openapi/tsolve-api.yaml; generated API output; frontend/src/features/review/pages/ExpiredTicketsPage*; review feature-local components/hooks/mocks and tests; docs/bug-log.md only for reproduced defects.
**Dependencies:** User approval of current spec (AC-007.1–007.8), existing KAN-24 base; production KAN-156/157 are future integration dependencies rather than implemented here.
**Verification:** Named AC-007.1–007.8 tests covering every risk in the extension, focused then full frontend checks, deterministic generation, trace and browser review. Record evidence and request agreement for feat(review): add expired ticket workflow (KAN-158). Do not begin KAN-159 before this feature's approved commit.

## Task 4: KAN-159 Review History

**Story:** STORY-008
**Feature:** review-history
**Description:** Implement the KAN-159 extension in the master/iteration design. Add the proposed read-only generated endpoint, scoped mock query and stable history records; replace ReviewHistoryPage placeholder with shared table, Department/decision/date URL filters, server pagination/sort, Ticket Detail links and query states. Invalidate history after existing successful decisions/send-back.
**Files:** frontend/openapi/tsolve-api.yaml; generated API output; frontend/src/features/review/pages/ReviewHistoryPage*; review feature-local hooks/components/mocks and tests; existing review decision/send-back invalidation callers; docs/bug-log.md only for reproduced defects.
**Dependencies:** Current STORY-008 spec approval; committed KAN-158 and inherited KAN-24 detail. No backend/SSE/Unpublish mutation delivery.
**Verification:** AC-008.1–008.7 tests and design edge cases; focused tests, trace, full required frontend checks and deterministic generation. No manual browser testing per user. Review before reporting completion and request agreement for feat(review): add review history (KAN-159).

## Task 5: Shared UUID storage for Review (KAN-24)

**Story:** STORY-009
**Feature:** review-storage
**Description:** Implement AC-009.9 and R13. Evolve the shared Ticket table, add Evidence and Review decision storage, and preserve import rows and event delivery.
**Files:** Tenant Liquibase changelog, Ticket entity and repository, import decision entity, import confirmation service and event, affected import tests and Review migration integration test.
**Dependencies:** Approved STORY-009, current Liquibase baseline and database/02_tenant.sql.
**Verification:** PostgreSQL upgrade test, import regressions, backend verification and Spotless.

## Task 6: Atomic Review decisions (KAN-24)

**Story:** STORY-009
**Feature:** review-decision-transaction
**Description:** Implement the transaction for AC-009.4–009.8, covering Approve, Reject and Request Changes. Keep it inside the Ticket service boundary so ticket state and decision history share the same transaction. Accept Account and managed Project scope from a trusted internal caller. Keep HTTP integration in Task 7.
**Files:** Ticket domain model, repository and decision service; decision history entity and repository; PostgreSQL integration tests in the Review test scope.
**Dependencies:** Task 5. A scoped PostgreSQL test supplies the authorized Account and Project set.
**Verification:** Real PostgreSQL tests for decisions, rejection of invalid batches, competing decisions and rollback; run backend verification and Spotless.

## Task 7: Review decision endpoints (KAN-24)

**Story:** STORY-009
**Feature:** review-decision-endpoints
**Description:** Connect the three existing OpenAPI mutations to Task 6. Use an internal access interface for the verified Workspace Account and managed Projects. Deny access when its production adapter or binding is absent. Cover AC-009.3 and the decision API portion of AC-009.4–009.8.
**Files:** Review controller, access interface and two-Workspace API integration tests.
**Dependencies:** Task 6. Tests implement the trusted Workspace and membership contract against two PostgreSQL databases.
**Verification:** Check session, role, scope, UUID batch and feedback validation, cross-Workspace denial and committed decisions through HTTP.

## Task 8: Record Review Queue entry time (KAN-24)

**Story:** STORY-009
**Feature:** review-queue-entry-time
**Description:** Implement AC-009.11. A tenant migration records when a Solution Form ticket enters Pending review. Keep unknown historical entry times null. Record a new time on a new entry without changing the due date.
**Files:** Tenant Liquibase changelog and Review storage and transaction integration tests.
**Dependencies:** Task 5 and approved queue entry time criteria.
**Verification:** PostgreSQL upgrade and lifecycle tests, backend verification and Spotless.

## Task 9: Production Review reads and web integration (KAN-24)

**Story:** STORY-009
**Feature:** review-production-api
**Description:** Implement AC-009.1–009.2, AC-009.10 and AC-009.12. Connect queue, eligible IDs and detail to persisted data, expose the nullable queue entry time and verify the existing web decision callers through the production contract.
**Files:** Review controller, services, tests and existing OpenAPI or web Review files where needed.
**Dependencies:** Tasks 7 and 8 and Workspace-scoped Project metadata including public Project and Department IDs.
**Verification:** Backend authorization, concurrency and rollback tests, plus real web API integration.

## Task 10: Request Changes feedback in Jira (KAN-24)

**Story:** STORY-009
**Feature:** review-jira-feedback
**Description:** Complete the Jira clause of AC-009.6 and cover R15.
**Files:** Jira issue panel and Review feedback boundary and tests.
**Dependencies:** Task 9 and verified Jira issue and writer context.
**Verification:** MSG64 for the writer and denial for an unrelated issue, Account or Workspace.

## Task 11: Email the writer after Reject or Request Changes (KAN-155)

**Story:** STORY-010
**Feature:** review-email-notification
**Description:** Implement AC-010.1–010.6. `TicketDecisionServiceImpl` publishes the saved Reject and Request Changes decision ids inside the decision transaction. An after-commit listener enqueues one `review-notification` tenant job per decision id when `TenantJobService` is available, and logs only a count on failure. The job handler loads the decision, ticket and writer account in the Workspace and calls the KAN-162 `ReviewNotificationSender`; delivery failure fails the job so JobRunr retries it.
**Files:** `ticket/event/ReviewFeedbackDecidedEvent.java`, `ticket/entity/ReviewDecisionRecord.java` (getters), `ticket/service/impl/TicketDecisionServiceImpl.java`, `review/service/impl/ReviewNotificationEnqueuer.java`, `review/service/impl/ReviewNotificationJobHandler.java`, tests in `review/TicketDecisionIT.java` and `review/service/impl/`.
**Dependencies:** KAN-24 decisions (PR #137), KAN-102 tenant jobs (PR #139), KAN-162 SMTP sender (PR #131).
**Verification:** Unit tests for enqueue and job outcomes, a PostgreSQL test that jobs are enqueued only after commit and never after rollback, `mvn verify` with Spotless.

## Task 12: Production Review History read API (KAN-159)

**Story:** STORY-011
**Feature:** review-history-api
**Description:** Implement AC-011.1–011.6. `GET /api/v1/review-history` in `ReviewReadController` resolves the caller's managed Projects through `ReviewWorkspaceAccess`, and `TicketReviewReadService.history` pages the stored `review_decision` rows joined to ticket and reviewer account in the database, with the Department, decision and Vietnam-time date filters. Invalid dates return MSG39; other invalid values MSG06. The existing generated web hook needs no change.
**Files:** `review/controller/ReviewReadController.java`, `ticket/service/TicketReviewReadService.java`, `ticket/service/impl/TicketReviewReadServiceImpl.java`, `ticket/repository/ReviewDecisionRecordRepository.java`, `ticket/dto/TicketReviewView.java`, `ticket/exception/InvalidReviewHistoryFilterException.java`, `frontend/openapi/tsolve-api.yaml` (description only), tests in `review/`.
**Dependencies:** KAN-24 storage and read APIs (PR #137).
**Verification:** PostgreSQL tests for scope, filters, mapping and paging; HTTP tests for 400/401/403; `mvn verify`.

## Task 9 addendum: Project membership adapter (KAN-24)

**Story:** STORY-009
**Feature:** review-production-api
**Description:** Activate AC-009.1, AC-009.2, AC-009.10 and AC-009.12 outside tests (design: "Project membership adapter"). Add `project_membership` from `database/02_tenant.sql` with UUID references and implement `ReviewWorkspaceAccess` over it, failing closed for a missing or inactive Account.
**Files:** `db/changelog/changes/017-project-membership.sql`, `db.changelog-master.xml`, `review/entity/ProjectMembership*.java`, `review/repository/ProjectMembershipRepository.java`, `review/service/impl/ProjectMembershipReviewAccess.java`, `review/ProjectMembershipReviewAccessIT.java`; the two API ITs mark their test adapter `@Primary`.
**Dependencies:** Task 9.
**Verification:** PostgreSQL test of managed and readable Projects, inactive Account, foreign Project; `mvn verify`.

## Task 13: Review Queue event stream (KAN-154)

**Story:** STORY-012
**Feature:** review-queue-events-api
**Description:** Implement AC-012.1–012.4. A tenant Liquibase changeset adds `notify_review_queue()` and the trigger that NOTIFYs channel `review_queue` with the Project UUID on entry to or exit from Pending review. `GET /api/v1/review-queue/events` (Project Manager) resolves managed Projects through `ReviewWorkspaceAccess` and registers an `SseEmitter` with `ReviewQueueEventService`, which LISTENs per Workspace, filters by managed Project, de-duplicates nothing itself, and sends `:hb` heartbeats. OpenAPI entry first.
**Files:** `frontend/openapi/tsolve-api.yaml`, `backend/src/main/resources/db/changelog/changes/019-review-queue-notify.sql` + master changelog, `review/controller/ReviewQueueEventController.java`, `review/service/ReviewQueueEventService.java`, `review/service/impl/ReviewQueueEventServiceImpl.java`, tests `review/ReviewQueueEventsIT.java`.
**Dependencies:** KAN-24 queue and decisions (PR #137), queue entry trigger (Task 8).
**Verification:** PostgreSQL IT: submit and decide in Workspace ACME → event within 5 s only on the managing stream; nothing for BETA or an unmanaged Project; rollback sends nothing; batch sends one event; 401/403; heartbeat. `mvn verify`.

## Task 14: Review Queue live refresh in the web app (KAN-154)

**Story:** STORY-012
**Feature:** review-queue-events-web
**Description:** Implement AC-012.5–012.7. `useReviewQueueEvents` opens the stream while the Review Queue page is mounted, invalidates the queue and ticket-ids queries on `queue-changed` and on (re)open, and closes on unmount; `useReviewQueue` stops 5 s polling while connected.
**Files:** `frontend/src/features/review/hooks/useReviewQueueEvents.ts` (+ test), `frontend/src/features/review/hooks/useReviewQueue.ts` (+ test), the Review Queue page component that mounts both, `src/shared/api/generated` (regenerated).
**Dependencies:** Task 13 contract.
**Verification:** Vitest with a fake EventSource for each criterion; `npm run format:check`, `lint`, `typecheck`, `test`, `build`; `generate:api` leaves no diff.

## Task 15: Review Queue event stream hardening (PR #155 review)

**Story:** STORY-012
**Feature:** review-queue-events-hardening
**Description:** Fix AC-012.1–012.3 risks found in review: open the LISTEN connection on the listener thread instead of under the shared lock; move SSE sends to a small send pool with per-subscription coalescing and drop a stream whose send fails; re-check managed Projects with each heartbeat and stop or complete streams that lost them (design "PR #155 review fixes"). Add tests for last-unsubscribe listener close, reconnect resync after a lost listener connection, a lost Project, and a slow stream not delaying another.
**Files:** `review/service/impl/ReviewQueueEventServiceImpl.java`, `review/service/ReviewQueueEventService.java`, `review/controller/ReviewQueueEventController.java`, `review/ReviewQueueEventsIT.java` (and a unit test under `review/service/impl/` if timing needs fakes).
**Dependencies:** Task 13.
**Verification:** `ReviewQueueEventsIT` and the new tests; full `mvn verify`; trace STORY-012.

## Task 16: Production Expired tickets and send-back (KAN-156)

**Story:** STORY-013
**Feature:** review-send-back-api
**Description:** Implement AC-013.1–013.9 (design "KAN-156 extension"). Changeset `024-review-send-back-decision.sql` widens `ck_review_decision` with SEND_BACK. `GET /api/v1/expired-tickets` and `/ticket-ids` (Project Manager) list EXPIRED Solution Form tickets of managed Projects with the Department filter, sorts and derived `expiredAt`/`previousStatus`. `POST /api/v1/reviews/send-back` validates the whole batch, then moves the tickets to PENDING_REVIEW with the recalculated due date and one SEND_BACK `review_decision` each, in one transaction and without a notification job. Review History returns SEND_BACK. OpenAPI wording first; client regenerated.
**Files:** `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated` (regenerated), `backend/src/main/resources/db/changelog/changes/024-review-send-back-decision.sql` + master changelog, `review/controller/ReviewReadController.java`, `review/controller/ReviewDecisionController.java`, the stored-decision enum in `ticket/entity/`, `ticket/service/TicketReviewReadService.java` + impl, `ticket/service/TicketDecisionService.java` + impl, `ticket/repository/TicketRepository.java`, `ticket/dto/TicketReviewView.java`; tests `review/ExpiredTicketsApiIT.java`, `review/SendBackApiIT.java`, `review/ReviewHistoryApiIT.java`, `frontend/src/features/review/pages/ExpiredTicketsPage.test.tsx`.
**Dependencies:** KAN-24 storage, decisions and membership (Tasks 5–9), queue entry trigger (Task 8), History API (Task 12).
**Verification:** PostgreSQL ITs for scope, filter, sorts, derived fields, the atomic batch, due date with two ranges and the Vietnam day boundary, kept Solution/Evidence, SEND_BACK rows, 400/401/403/404/409 and History SEND_BACK; `mvn verify`; frontend `format:check`, `lint`, `typecheck`, `test`, `build`, `generate:api` with no diff; `sdd.ts trace ticket-review STORY-013`.

## Task 17: JOB-02 expires overdue tickets (KAN-157)

**Story:** STORY-014
**Feature:** review-expiry-job
**Description:** Implement AC-014.1–014.8 as in the master's "KAN-157 extension". Changelog `025-review-ticket-expiry.sql`; `ReviewExpiryService` + impl with one `UPDATE … RETURNING project_id` for PENDING_REVIEW and CHANGES_REQUESTED tickets due before today (Vietnam), skipping deleted Departments, plus a per-Project log line; `ReviewExpiryDispatchHandler`, `ReviewExpiryJobHandler` (`@Job(retries = 0)`, own 15-minute retry up to 3 attempts, skips non-Active Workspaces) and `ReviewExpiryRegistration` (recurring id `review-job-02-expire-overdue`, `0 0 * * *`, Asia/Ho_Chi_Minh), all only with `tsolve.worker.enabled=true`. Test first.
**Files:** `backend/src/main/resources/db/changelog/changes/025-review-ticket-expiry.sql` + `db.changelog-master.xml`; `review/dto/ReviewExpiry{Dispatch,Job}Request.java`; `review/service/ReviewExpiryService.java`; `review/service/impl/ReviewExpiry{ServiceImpl,DispatchHandler,JobHandler,Registration}.java`; `review/repository/ReviewExpiryRepository.java`; tests `review/ReviewExpiryIT.java`, `review/service/impl/ReviewExpiry{JobHandler,DispatchHandler,Registration}Test.java`.
**Dependencies:** worker Task 3 (`WorkerTenantService.activeWorkspaceIds()`); STORY-012 trigger (Task 13); tenant ticket storage (Task 5).
**Verification:** named AC-014 tests; PostgreSQL IT for the UPDATE, dates around VN midnight, Department, columns, queue and eligible ids, idempotence, rollback; `mvn verify` (tests + spotless); `sdd.ts trace ticket-review STORY-014`.

## Task 18: Expired list reads the stored expiry columns (KAN-307)

**Story:** STORY-013
**Feature:** review-expired-stored-columns
**Description:** Implement the changed AC-013.3 and AC-013.4 (master "KAN-307 change"). Map `ticket.expired_at` and `ticket.status_before_expiry` read-only on `Ticket`; `findExpiredTickets` returns them; the Expired list reports the stored expiry time and previous status, falling back per column to the KAN-156 derived values (00:00 VN after the due date, else `updated_at`; PENDING_REVIEW) when null; the expiredAt sort orders the reported value. OpenAPI description updated; client regenerated. Test first.
**Files:** `backend/src/main/java/vn/tsolve/ticket/entity/Ticket.java`, `ticket/repository/TicketRepository.java`, `ticket/dto/TicketReviewView.java`, `ticket/service/impl/TicketReviewReadServiceImpl.java`; `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated` (regenerated); tests `review/ExpiredTicketsApiIT.java`.
**Dependencies:** Task 16 (Expired list), Task 17 (changeset 025 and JOB-02).
**Verification:** `ExpiredTicketsApiIT` tests named AC-013.3/AC-013.4 for a CHANGES_REQUESTED ticket with stored columns, a null-columns ticket and the expiredAt sort across both; `mvn verify`; `generate:api` with no diff after regeneration; `sdd.ts trace ticket-review STORY-013`.

## Task 19: Branded HTML review email (STORY-010 change)

**Story:** STORY-010
**Feature:** review-email-html
**Description:** Implement the reworded AC-010.2 and the new AC-010.7–010.9, as described in the master's "STORY-010 change: branded HTML email" section. Add the classpath template and `ReviewEmailRenderer` (escaping, line breaks, Vietnam time). Change `ReviewNotificationSender` to send a multipart HTML and plain-text message from "T-Solve <TSOLVE_SMTP_FROM>", with the new subjects. Widen `ReviewNotification` and `findWriterNotification` (ticket title, Project, reviewer, writer name, decision time, ticket id). In the job handler, build the Ticket Detail link from the bound Workspace's site host, and send without the button when there is no host. The markup follows `04-plans/ticket-review/review-email-mockup.html`. No new dependency, no schema change. Write the tests first.
**Files:** `backend/src/main/resources/mail/review-notification.html`; `backend/src/main/java/vn/tsolve/worker/client/{ReviewNotificationSender,ReviewEmailRenderer,ReviewEmail}.java`; `worker/service/impl/ReviewNotificationJobHandler.java`; `ticket/dto/ReviewNotification.java`; `ticket/repository/ReviewDecisionRecordRepository.java`; `ticket/service/impl/ReviewNotificationServiceImpl.java`; an identity `service/` interface and impl for the Workspace site host, if none exists; `.env.example` (comment: the sender display name is fixed to T-Solve). Tests: `worker/client/ReviewEmailRendererTest.java`, `ReviewNotificationSenderTest.java`, `ReviewNotificationSenderIT.java` (multipart parts and From name), `worker/service/impl/ReviewNotificationJobHandlerTest.java`, plus the notification query IT.
**Dependencies:** Task 11 (review-email-notification), KAN-162 SMTP sender.
**Verification:** Tests named AC-010.2, AC-010.7, AC-010.8 and AC-010.9 cover: both decisions; a missing writer name and a missing reviewer name; `<script>` in the title and the reason coming out escaped; line breaks kept; a line break in the key replaced in the subject; no link when there is no host; and the From display name. `mvn verify` passes (tests and Spotless). `sdd.ts trace ticket-review STORY-010` passes.

## Task 20: Review email through the worker outbox (KAN-162)

**Story:** STORY-010
**Feature:** review-email-outbox
**Description:** Implement the merged AC-010.1–010.9 (master design "KAN-162 change"). `ReviewNotificationEnqueuer` builds the KAN-333 `ReviewEmail` for each Reject / Request Changes decision after commit (data and site-host link as in the job handler), renders it with `ReviewEmailRenderer` into one `OutboundEmail` (subject, text, HTML) and queues it through `EmailOutboxService`; delete `ReviewNotificationJobHandler`. Rewrite the existing STORY-010 tests against the outbox. Test first.
**Files:** `backend/src/main/java/vn/tsolve/worker/service/impl/ReviewNotificationEnqueuer.java`, `ReviewNotificationJobHandler.java` (delete); tests `backend/src/test/java/vn/tsolve/worker/service/impl/ReviewNotification*`.
**Dependencies:** worker Task 5 (`email-outbox`), same branch `feat/KAN-162-worker-email-outbox`.
**Verification:** tests named AC-010.1–010.9, including a PostgreSQL test that a row is stored only after commit, never after rollback, and none for Approve or a ticket with no writer; `mvn verify`; `sdd.ts trace ticket-review STORY-010`.

## Task 21: Review email link fallback (KAN-162)

**Story:** STORY-010
**Feature:** review-email-link-fallback
**Description:** Fix the findings of the task 20 review (artifacts/06-evaluation/ticket-review/task-20-review-email-outbox-review.md), test-first and logged in docs/bug-log.md. No acceptance criterion changes. AC-010.8: when the site-host lookup throws, the email is still queued without the button and the link; the host is looked up once per event, not once per decision. Rename the test `stopsAtTheFirstFailedEnqueue_BUG_164` so its name says what it asserts.
**Files:** `backend/src/main/java/vn/tsolve/worker/service/impl/ReviewNotificationEnqueuer.java`; tests `backend/src/test/java/vn/tsolve/worker/service/impl/ReviewNotificationEnqueuerTest.java`, `ReviewNotificationEnqueueBugTest.java`; `docs/bug-log.md`.
**Dependencies:** Task 20.
**Verification:** test named AC-010.8 with the BUG id; `sdd.ts trace ticket-review STORY-010`.

## Task 22: Jira feedback for a Rejected ticket (STORY-009 change)

**Story:** STORY-009
**Feature:** jira-rejected-feedback
**Description:** AC-009.13: `GET /api/v1/jira-app/issues/{issueKey}/review-feedback` also answers the verified writer of a
Rejected Solution Form ticket with its latest Reject decision as code `REJECTED`, params `manager_name` and `reason`; no
feedback when the reviewer's name is missing or blank. MSG64 stays as it is.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/ticket/repository/TicketRepository.java`,
  `ticket/service/TicketReviewReadService.java`, `ticket/service/impl/TicketReviewReadServiceImpl.java`,
  `ticket/dto/TicketReviewView.java`, `review/controller/JiraReviewFeedbackController.java`, its tests,
  `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**`
**Dependencies:** none (requested by jira-app Task 15)
**Estimated size:** small

## Task 23: AI check on Ticket Detail (KAN-462)

**Story:** STORY-015
**Feature:** ai-review-assist
**Description:** AC-015.1–015.8. Backend: `POST /api/v1/tickets/{ticketId}/ai-review` in a new `AiReviewController`; `AiReviewService` checks scope like the decisions (signed-in Workspace, managing Project Manager, Pending review Solution Form ticket; 401/403/404/409 before any AI call), builds the system prompt (checks of AC-015.3, ticket text is data) and the user message from the seven fields, calls `LlmClient` with the findings JSON schema, validates and trims the answer (≤ 10 findings, HIGH first, texts ≤ 500), maps `AiUnavailableException` or a schema mismatch to 503 `MSG_NEW_AI_REVIEW_1`. Nothing stored or logged. Frontend: an "AI check" button on Ticket Detail shown only with the decision controls, a findings panel grouped by severity, MSG_NEW_AI_REVIEW_2 when empty, error with retry; MSW handler and fixtures. Test first.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/review/controller/AiReviewController.java`, `review/service/AiReviewService.java`, `review/service/impl/AiReviewServiceImpl.java`, `review/dto/AiReviewResult.java`, `review/dto/AiReviewFinding.java`, their tests; `frontend/src/features/review/components/AiReviewPanel.tsx` and its test
- Modify: `frontend/src/features/review/components/ReviewTicketDetail.tsx`, `frontend/src/features/review/mocks/**`, `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**`
**Dependencies:** ai STORY-001 `LlmClient` (passing)
**Estimated size:** medium
**Verification:** tests named AC-015.1–015.8 with a stubbed `LlmClient` (findings, empty, schema mismatch, AI failure, each refused case asserts no AI call); `mvn verify`; frontend format/lint/typecheck/test/build, `generate:api` leaves no diff; `sdd.ts trace ticket-review STORY-015`.

## Task 24: Review email links to the Jira issue (STORY-010 change)

**Story:** STORY-010
**Feature:** review-email-jira-link
**Description:** AC-010.8 (changed 2026-11-26): the email button and the plain-text link go to
`<Jira site>/browse/<source ticket key>` — the site of the Workspace's Jira service account (`JiraServiceAccount.current()`)
with trailing slashes removed, the key path-encoded — instead of Ticket Detail on the Workspace site. No button and no
link when there is no usable service account, the site is not https, or the key is blank; the site is read once per
event, not once per decision. AC-010.7: the button reads "Open in Jira" (Reject) or "Update in Jira" (Request Changes).
The footer and every other part of the email stay as they are.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/worker/service/impl/ReviewNotificationEnqueuer.java`,
  `backend/src/main/java/vn/tsolve/worker/client/ReviewEmailRenderer.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/ReviewNotificationService.java` and its impl (new `jiraSiteUrl()`:
  worker may not call `tracker` directly, because `tracker` already depends on `worker`; `ticket` already uses
  `tracker`'s `JiraServiceAccount`)
- Test: `ReviewNotificationEnqueuerTest`, `ReviewNotificationEnqueueBugTest`, `ReviewEmailRendererTest`,
  `ReviewNotificationIT`, new `ticket/service/impl/ReviewNotificationServiceImplTest` (`…_AC_010_7`, `…_AC_010_8`)
**Covers:** AC-010.7, AC-010.8
**Dependencies:** none
**Estimated size:** small
**Verification:** targeted unit tests; `sdd.ts trace ticket-review STORY-010`.

## Task 25: Review new versions like Solution Form tickets (Issue Assist)

**Story:** STORY-016
**Feature:** review-update-version
**Description:** AC-016.1, AC-016.2, AC-016.6 and the rollback half of AC-016.7 (master "Issue Assist redesign",
STORY-016). `TicketSource.isReviewed()` (SOLUTION_FORM or UPDATE) replaces every SOLUTION_FORM check of STORY-009..015
in Java, JPQL and native SQL (queue, eligible ids, detail `canDecide`, decisions, send-back, Expired list, JOB-02, review
email query, Jira feedback — highest version first —, Review History, AI check). Changeset `0NN-review-update-source.sql`
replaces the trigger functions of 009 and 019 with `source IN ('SOLUTION_FORM', 'UPDATE')`. Reject of an UPDATE Ticket
calls ticket-repository's AC-013.8 step in the same transaction; its failure rolls the Reject back. Contract:
`ReviewQueueItem` and `ReviewTicketDetail` gain `version` and `replacesTicketId`; frontend `VersionTag` ("v2" + link to
the replaced version) in the queue row and the Ticket Detail header; MSW fixtures gain an Update ticket. Test first.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/0NN-review-update-source.sql`,
  `frontend/src/features/review/components/VersionTag.tsx`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`,
  `backend/src/main/java/vn/tsolve/ticket/entity/TicketSource.java`,
  `backend/src/main/java/vn/tsolve/ticket/repository/TicketRepository.java`,
  `backend/src/main/java/vn/tsolve/ticket/repository/TicketDecisionRepository.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketDecisionServiceImpl.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketReviewReadServiceImpl.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/impl/ReviewNotificationServiceImpl.java`,
  `backend/src/main/java/vn/tsolve/ticket/dto/TicketReviewView.java`,
  `backend/src/main/java/vn/tsolve/ticket/mapper/TicketReviewMapper.java`,
  `backend/src/main/java/vn/tsolve/review/repository/ReviewExpiryRepository.java`,
  `backend/src/main/java/vn/tsolve/review/service/impl/AiReviewServiceImpl.java`,
  `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**` (regenerated),
  `frontend/src/features/review/components/ReviewQueueTable.tsx`,
  `frontend/src/features/review/components/ReviewTicketDetail.tsx`, `frontend/src/features/review/mocks/data.ts`,
  `frontend/src/features/review/mocks/state.ts`
- Test: `backend/src/test/java/vn/tsolve/review/ReviewUpdateVersionIT.java` (E1, E2, E6: queue, decisions, send-back,
  JOB-02, History, email row, Jira feedback of the latest version, trigger entry time and NOTIFY for an Update ticket,
  rollback when the replaced Ticket cannot move), `frontend/src/features/review/components/VersionTag.test.tsx`
**Covers:** AC-016.1, AC-016.2, AC-016.6, AC-016.7
**Dependencies:** ticket-repository STORY-013 storage (`version`, `replaces`, source UPDATE, AC-013.8 step) on main
**Estimated size:** medium
**Verification:** tests named AC-016.1, AC-016.2, AC-016.6, AC-016.7; `mvn verify`; frontend `format:check`, `lint`,
`typecheck`, `test`, `build`, `generate:api` with no diff; `sdd.ts trace ticket-review STORY-016`.

## Task 26: "Use for the whole company" on Approve (Issue Assist)

**Story:** STORY-016
**Feature:** review-whole-company
**Description:** AC-016.3, AC-016.4, AC-016.5 and the 400 half of AC-016.7 (master STORY-016). `ApproveRequest` gains
`useForWholeCompany` (`StrictBooleanDeserializer`: only JSON true/false/null; null = false). `decide(APPROVED, …,
wholeCompany)` sets COMPANY on each approved Ticket of scope DEPARTMENT in the approval's transaction; PROJECT and COMPANY
stay. `ReviewQueueItem` gains `solutionScope`. Frontend `ApproveDialog` replaces the Approve ConfirmDialog in the queue
and Ticket Detail: checkbox unchecked on every open, disabled with "Restricted in Jira: this Project only" while every
selected Ticket on the page has scope PROJECT. Test first.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/review/controller/StrictBooleanDeserializer.java`,
  `frontend/src/features/review/components/ApproveDialog.tsx`
- Modify: `backend/src/main/java/vn/tsolve/review/controller/ReviewDecisionController.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/TicketDecisionService.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketDecisionServiceImpl.java`,
  `backend/src/main/java/vn/tsolve/ticket/repository/TicketRepository.java`,
  `backend/src/main/java/vn/tsolve/ticket/dto/TicketReviewView.java`, `frontend/openapi/tsolve-api.yaml`,
  `frontend/src/shared/api/generated/**` (regenerated), `frontend/src/features/review/hooks/useReviewDecisions.ts`,
  `frontend/src/features/review/pages/ReviewQueuePage.tsx`,
  `frontend/src/features/review/components/ReviewTicketDetail.tsx`, `frontend/src/features/review/mocks/handlers.ts`,
  `frontend/src/features/review/mocks/data.ts`
- Test: `backend/src/test/java/vn/tsolve/review/ReviewWholeCompanyIT.java` (E3 mixed scopes, E4 `"true"`/`1`/null, E5
  stale batch rolls back the scope), `backend/src/test/java/vn/tsolve/review/controller/StrictBooleanDeserializerTest.java`,
  `frontend/src/features/review/components/ApproveDialog.test.tsx` (E24)
**Covers:** AC-016.3, AC-016.4, AC-016.5, AC-016.7
**Dependencies:** ticket-repository STORY-011 (`ticket.scope`) on main
**Estimated size:** small–medium
**Verification:** tests named AC-016.3–AC-016.5, AC-016.7; `mvn verify`; frontend checks and `generate:api` with no
diff; `sdd.ts trace ticket-review STORY-016`.

## Task 27: Needs update from ratings and wrong marks (Issue Assist)

**Story:** STORY-017
**Feature:** review-needs-update-signals
**Description:** AC-017.1–AC-017.8 (master STORY-017). Events `TicketRatingChangedEvent(ticketId)` and
`SuggestionMarkedWrongEvent(ticketId)` in `review/event` (published later by `search` and `triage`).
`NeedsUpdateSignalListener` (AFTER_COMMIT, catches and logs the Ticket UUID only) → `NeedsUpdateSignalService.check`
(REQUIRES_NEW): lock, Published only, counts since the last STILL_RIGHT (ratings by `updated_at`; distinct wrong-mark
Resolvers within the window), thresholds per Project over the environment defaults, on a signal the ticket-repository
transition step to NEEDS_UPDATE and one decision NEEDS_UPDATE with `reviewer_id` null, `reviewer = 'T-Solve'` (P1) and the
signal text. `NeedsUpdateDefaults` reads and validates the four variables at start. Ports `NeedsUpdateThresholds` and
`SuggestionWrongMarks` with empty stand-ins. `.env.example` gains the four variables. Test first.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/review/event/TicketRatingChangedEvent.java`,
  `review/event/SuggestionMarkedWrongEvent.java`, `review/config/NeedsUpdateDefaults.java`,
  `review/service/NeedsUpdateSignalService.java`, `review/service/NeedsUpdateThresholds.java`,
  `review/service/SuggestionWrongMarks.java`, `review/dto/ProjectThresholds.java`,
  `review/service/impl/NeedsUpdateSignalServiceImpl.java`, `review/service/impl/NeedsUpdateSignalListener.java`,
  `review/service/impl/StandInNeedsUpdateThresholds.java`, `review/service/impl/StandInSuggestionWrongMarks.java`
  (all under `backend/src/main/java/vn/tsolve/`)
- Modify: `backend/src/main/java/vn/tsolve/ticket/repository/TicketRepository.java` (rating counts, last STILL_RIGHT
  time), `backend/src/main/resources/application.yml` (the four `${REVIEW_NEEDS_UPDATE_…:}` keys), `.env.example`
- Test: `backend/src/test/java/vn/tsolve/review/NeedsUpdateSignalIT.java` (E7 concurrent ratings, E8 failing check keeps
  the rating, E9 old ratings and marks, E11 not Published, the stored decision and its reason text),
  `backend/src/test/java/vn/tsolve/review/service/impl/NeedsUpdateSignalServiceImplTest.java` (E10 boundaries, E13
  partial Project values, E14 distinct Resolvers, AC-017.6 stand-in),
  `backend/src/test/java/vn/tsolve/review/config/NeedsUpdateDefaultsTest.java` (E12)
**Covers:** AC-017.1, AC-017.2, AC-017.3, AC-017.4, AC-017.5, AC-017.6, AC-017.7, AC-017.8
**Dependencies:** ticket-repository STORY-012 (NEEDS_UPDATE status, transition step, NEEDS_UPDATE/STILL_RIGHT in
`ck_ticket_decision`) on main; `search` (rating event) and `triage` (mark event, `SuggestionWrongMarks`) are later
publishers — this task works and is tested without them
**Estimated size:** medium
**Verification:** tests named AC-017.1–AC-017.8; `mvn verify`; `sdd.ts trace ticket-review STORY-017`.

## Task 28: Needs update list, assignment and Still right API (Issue Assist)

**Story:** STORY-018
**Feature:** review-needs-update-api
**Description:** AC-018.1–AC-018.7 (master STORY-018). `GET /api/v1/needs-update-tickets` (Department filter, page,
size, sort `enteredAt` asc by default) → `NeedsUpdateTicketPage` with signals counted since the last STILL_RIGHT, the
assignee's name and the open new version's status; `GET /api/v1/needs-update-tickets/{ticketId}/assignees` (D-R6:
ACTIVE TICKET_RESOLVER or PROJECT_MANAGER accounts that pass `ScopeAccessService.canAccessDepartment` for the Ticket's
Department); `POST /api/v1/reviews/assign-update` → 204 (404 → 403 → 409 → 400; sets `update_assignee_id`, audit
`ASSIGN_UPDATE` with `assigneeId`); `POST /api/v1/reviews/still-right` → `{count}` (whole batch or none; 409 for a Ticket
not in Needs update or with an open new version; transition to PUBLISHED and one STILL_RIGHT decision each). Review
History maps and filters NEEDS_UPDATE and STILL_RIGHT, actor "T-Solve" when `reviewer_id` is null. Changeset
`0NN-review-audit-assign-update.sql` widens `ck_audit_log_entry_action`. OpenAPI first, client regenerated. Test first.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/0NN-review-audit-assign-update.sql`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`,
  `backend/src/main/java/vn/tsolve/common/audit/AuditAction.java` (dashboard-audit path: waits for its approval, WP-06),
  `backend/src/main/java/vn/tsolve/review/controller/ReviewReadController.java`,
  `backend/src/main/java/vn/tsolve/review/controller/ReviewDecisionController.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/TicketReviewReadService.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketReviewReadServiceImpl.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/TicketDecisionService.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketDecisionServiceImpl.java`,
  `backend/src/main/java/vn/tsolve/ticket/repository/TicketRepository.java`,
  `backend/src/main/java/vn/tsolve/ticket/repository/TicketDecisionRepository.java`,
  `backend/src/main/java/vn/tsolve/ticket/dto/TicketReviewView.java`, `frontend/openapi/tsolve-api.yaml`,
  `frontend/src/shared/api/generated/**` (regenerated)
- Test: `backend/src/test/java/vn/tsolve/review/NeedsUpdateApiIT.java` (E15 Workspace/Project/role scope, E16 every
  refused assignee, E17 assign racing Still right, E18 open new version, E19 reason limits, list fields, sort, Department
  filter, empty page), `backend/src/test/java/vn/tsolve/review/ReviewHistoryApiIT.java` (AC-018.6, E20)
**Covers:** AC-018.1, AC-018.2, AC-018.3, AC-018.4, AC-018.5, AC-018.6, AC-018.7
**Dependencies:** Task 27 (decision NEEDS_UPDATE and P1); ticket-repository STORY-012 report table and STORY-013
`update_assignee_id` / `replaces` on main; dashboard-audit spec approved (for `AuditAction.java`)
**Estimated size:** medium–large
**Verification:** tests named AC-018.1–AC-018.7; `mvn verify`; `generate:api` with no diff; `sdd.ts trace ticket-review
STORY-018`.

## Task 29: The Needs update tab in the web app (Issue Assist)

**Story:** STORY-018
**Feature:** review-needs-update-tab
**Description:** AC-018.8–AC-018.10 (master STORY-018 "Frontend"). `NeedsUpdateTab` with the queue's Department filter,
`NeedsUpdateTable` (fields of AC-018.1, link to Ticket Detail, MSG04 when empty, multi-select) and the actions Assign
update (`AssignUpdateModal`, one row, picker from `/assignees`), Still right (`StillRightModal`, required reason ≤ 1,000)
and Withdraw (generated `unpublishTickets` after MSG21). Success: MSG_NEW_REVIEW_3, MSG_NEW_REVIEW_4 or MSG22 (P5), then
refresh; a refusal: its message (MSG06 when none), then refresh. Hooks call the generated client; MSW handlers on the
review store. Until Task 30 the tab is reached only through tests (no route of its own). Test first.
**Files:**
- Create: `frontend/src/features/review/pages/NeedsUpdateTab.tsx`,
  `frontend/src/features/review/components/NeedsUpdateTable.tsx`,
  `frontend/src/features/review/components/AssignUpdateModal.tsx`,
  `frontend/src/features/review/components/StillRightModal.tsx`,
  `frontend/src/features/review/hooks/useNeedsUpdateTickets.ts`,
  `frontend/src/features/review/hooks/useNeedsUpdateAssignees.ts`,
  `frontend/src/features/review/hooks/useNeedsUpdateActions.ts`,
  `frontend/src/features/review/mocks/needs-update-handlers.ts`
- Modify: `frontend/src/features/review/mocks/handlers.ts`, `frontend/src/features/review/mocks/data.ts`,
  `frontend/src/features/review/mocks/state.ts`, `frontend/src/shared/messages/catalog.ts` (MSG_NEW_REVIEW_3,
  MSG_NEW_REVIEW_4; `workspace` path)
- Test: `frontend/src/features/review/pages/NeedsUpdateTab.test.tsx` (rows and empty state, each action's success and
  refusal, E19 HTML reason rendered as text, E21 refused Withdraw, double-submit guard),
  `frontend/src/features/review/components/AssignUpdateModal.test.tsx`
**Covers:** AC-018.8, AC-018.9, AC-018.10
**Dependencies:** Task 28's contract in `tsolve-api.yaml` (the MSW mock is enough to build and test)
**Estimated size:** medium
**Verification:** tests named AC-018.8–AC-018.10; frontend `format:check`, `lint`, `typecheck`, `test`, `build`,
`generate:api` with no diff; `sdd.ts trace ticket-review STORY-018`.

## Task 30: One Review screen with tabs (Issue Assist)

**Story:** STORY-019
**Feature:** review-tabs
**Description:** AC-019.1–AC-019.3 (master STORY-019, P2). `paths.review = '/review'`; `ReviewPage` with antd Tabs
`queue` (Waiting for review, default), `expired`, `needs-update`, `history`, the key in `?tab=` (Back/Forward move between
tabs, unknown or missing → `queue`); the four existing bodies render unchanged inside, only the active tab mounted (the
queue SSE closes off its tab). `/review-queue`, `/expired-tickets` and `/review-history` redirect to their tab keeping
their other parameters. The Project Manager menu shows one "Review" entry. Route-table, menu and guard tests updated.
Test first.
**Files:**
- Create: `frontend/src/features/review/pages/ReviewPage.tsx`
- Modify: `frontend/src/features/review/routes.ts`, `frontend/src/features/review/index.ts`,
  `frontend/src/features/review/pages/ReviewQueuePage.tsx`, `frontend/src/features/review/pages/ExpiredTicketsPage.tsx`,
  `frontend/src/features/review/pages/ReviewHistoryPage.tsx`, `frontend/src/shared/routing/paths.ts`,
  `frontend/src/app/layout/menu-config.ts` (fe-foundation path), and the tests that name the old entries:
  `frontend/src/app/layout/menu-config.test.ts`, `frontend/src/app/router/route-table.test.tsx`,
  `frontend/src/app/router/routes.test.tsx`, `frontend/src/app/router/guards.test.tsx`
- Test: `frontend/src/features/review/pages/ReviewPage.test.tsx` (default tab, each tab's content, E22 unknown tab and
  old routes with filters, E23 Back/Forward and the stream only on the queue tab)
**Covers:** AC-019.1, AC-019.2, AC-019.3
**Dependencies:** Task 29 (the Needs update tab body)
**Estimated size:** small–medium
**Verification:** tests named AC-019.1–AC-019.3; full frontend checks; existing review page tests still pass unchanged
apart from their route; `sdd.ts trace ticket-review STORY-019`.

## Task 31: Member codes of the Jira review feedback (built by jira-app KAN-554)

**Story:** STORY-009
**Feature:** jira-feedback-member-codes
**Description:** Design: `artifacts/04-plans/jira-app/iteration-3/design.md`, "ticket-review `review-feedback`" (user
14/12: written in KAN-554, reviewed by the module owner). `ReviewJiraAccess` gains `inMemberIssue(caller, issueKey,
member -> …)`; the jira-app adapter `JiraIssueAccessReviewAdapter` implements it. `JiraReviewFeedbackController` keeps
the writer branch (MSG64, REJECTED) first; when it gives nothing, for a member of the issue's Project it returns
`NEEDS_UPDATE` {reason = the latest NEEDS_UPDATE decision's text}, `NEW_VERSION_OPEN` {} (Unpublished with an open new
version, ticket-repository D49) or `UNPUBLISHED` {manager_name, reason (null when none)}; a blank reason or name → no
feedback. The OpenAPI `code` enum gains the three codes. Test first.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/review/controller/JiraReviewFeedbackController.java`,
  `…/review/service/ReviewJiraAccess.java`, `…/ticket/service/TicketReviewReadService.java` (+ impl, repository query),
  `backend/src/main/java/vn/tsolve/jiraapp/service/impl/JiraIssueAccessReviewAdapter.java`,
  `frontend/openapi/tsolve-api.yaml`; generate only: `frontend/src/shared/api/generated/**`
- Test: `backend/src/test/java/vn/tsolve/review/JiraReviewFeedbackControllerTest.java`,
  `…/ticket/service/impl/TicketReviewReadServiceImplTest.java` (or the repository IT)
**Covers:** AC-009.13 (the member part; jira-app E11, E12)
**Dependencies:** Task 27 (NEEDS_UPDATE decisions) — passing
**Estimated size:** small
**Verification:** tests named AC-009.13; the writer's MSG64 and REJECTED tests unchanged; a non-member gets no
feedback; `generate:api` with no diff; `sdd.ts trace ticket-review STORY-009`.

---

## Task 32: No "Update in Jira" for a new version (KAN-585)

**Story:** STORY-010
**Feature:** update-version-email-no-jira
**Description:** `SolutionNotifier.decided` gives the target no `jiraIssueKey` when the decided Ticket is of source
Update, so notification AC-005.10 composes its SOLUTION_REJECTED and SOLUTION_CHANGES_REQUESTED email with only "Open
in T-Solve" (AC-010.1, ticket-repository D58). The source ticket key stays for display. Test first.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/ticket/service/impl/SolutionNotifier.java`
- Test: the `SolutionNotifier` unit test (create it if there is none) — AC-010.1: Solution Form ticket keeps
  `jiraIssueKey`, Update ticket gets none
**Covers:** AC-010.1
**Dependencies:** none
**Estimated size:** small
**Verification:** test named AC-010.1; `mvn verify`; `sdd.ts trace ticket-review STORY-010`.
