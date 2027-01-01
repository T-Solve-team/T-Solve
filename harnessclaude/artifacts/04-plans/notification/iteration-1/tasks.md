---
module: notification
date: 2026-12-07
total_tasks: 10
owner: Dev
---

# Tasks: notification — iteration 1

Spec: artifacts/03-modules/notification/spec.md  
Master: artifacts/04-plans/notification/design.md  
Iteration design: [design.md](design.md)

Tasks 1–7 are backend slices, with contract and generated client updates where needed. Tasks 8–10 are frontend slices. During implementation, each task needs the current spec approval, its own verification and the user's agreed commit before the next feature. D references point to the master design decisions. R references point to the iteration design.

**Backend gate (in `backend/`):** `mvn spotless:apply`, `mvn verify` and `mvn spotless:check` with the shared integration test stack running.  
**Frontend gate (in `frontend/`):** `npm run format:check`, `npm run lint`, `npm run typecheck`, `npm run test`, `npm run build`. Regenerate with `npm run generate:api` and check for no additional diff in `src/shared/api/generated` against the checkpointed generated output.  
**Trace (from root):** `bun harnessclaude/hooks/sdd.ts check notification` for plan structure and `bun harnessclaude/hooks/sdd.ts trace notification` against implemented, module-owned tests. Java method names use the harness-supported underscore equivalent. Include all named tests in the task, with production evidence from real dependencies where specified.

## Task 1: Persist notifications through the notify port

**Story:** STORY-001, STORY-007  
**Feature:** notification-persistence  
**ACs:** AC-001.1, AC-001.2, AC-001.3, AC-001.4, AC-001.5, AC-001.6, AC-001.7, AC-001.8, AC-007.2, AC-007.3, AC-007.4  
**Description:** Implement the thirteen-value N2 `NotificationType` enum and `NotificationTarget` with optional `jiraIssueKey`. Add the nullable `jira_issue_key` column to `notification` in the tenant Liquibase changeset and map it in persistence. Implement the port and commit-aware writes. Return immediately for an empty recipient set before any other validation, and validate nonempty calls before writing. Return only inserted records to the internal post-commit delivery path. Show duplicate suppression against real PostgreSQL and repeat without an event key as a separate call. Wire producers in Task 6 once delivery is available.  
**Files:** backend/src/main/java/vn/tsolve/notification/{dto,entity,repository,service,service/impl}/; backend/src/main/resources/db/changelog/{db.changelog-master.xml,changes/NNN-create-notification.sql}; backend/src/test/java/vn/tsolve/notification/{NotificationPersistenceIT.java,service/impl/NotificationServiceImplTest.java}  
**Dependencies:** Tenant migration, identity Account lookup and D6 recipient storage. R1–R3.  
**Estimated size:** Medium  
**Verification:** mvn '-Dtest=NotificationServiceImplTest' test; mvn '-Dit.test=NotificationPersistenceIT' verify; run backend gate.

**Planned tests**

- `NotificationPersistenceIT`
  - `AC_001_1_storesUnreadSnapshotPerDistinctRecipient`
  - `AC_001_1_roundTripsAllThirteenTypesAndNullableSolutionJiraIssueKey`
  - `AC_001_2_commitsSeparatelyAndSkipsSenderRollback`
  - `AC_001_3_concurrentReplayInsertsOnce`
  - `AC_001_4_skipsInactiveOrMissingAccounts`
  - `AC_007_2_bindsCapturedWorkspaceWithOverlappingIds`
  - `AC_007_3_persistsOnlySpecifiedSnapshot`
  - `AC_007_4_preservesRowsOnDeactivation`
- `NotificationServiceImplTest`
  - `AC_001_5_rejectsInvalidInputsBeforeWriteForNonemptyRecipients`
  - `AC_001_6_containsAndRedactsPostCommitFailure`
  - `AC_001_7_emptySetReturnsWithoutValidatingInvalidArgumentsOrWriting`
  - `AC_001_8_truncatesUnicodeTitleWithEllipsis`

## Task 2: Serve scoped notification list and unread count

**Story:** STORY-002, STORY-003, STORY-007  
**Feature:** notification-read-api  
**ACs:** AC-002.1, AC-002.6, AC-003.1, AC-003.2, AC-003.8, AC-007.1  
**Description:** Write GET OpenAPI shapes with all thirteen N2 enum values first and regenerate. Implement validated paging, stable mapping and scoped target links. Use `/issue-assist/<issueKey>` for Issues, `/tickets/<uuid>` for Solutions, `/knowledge-gaps/<uuid>` for Knowledge gaps once the screen is available, `/review-queue` for PROJECT_HANDED_OVER and `/jira-integration/projects/<uuid>` for DEFAULT_RESOLVER_CLEARED. Measure HTTP p95 under 200 ms with 10,000 rows for one Account; record query plan and test setup.  
**Files:** frontend/openapi/tsolve-api.yaml; frontend/src/shared/api/{index.ts,generated/}; backend/src/main/java/vn/tsolve/notification/{controller,dto,mapper,repository,service,service/impl}/; backend/src/test/java/vn/tsolve/notification/NotificationReadApiIT.java  
**Dependencies:** Task 1, shared API review and target route handoffs in the iteration design. R1, R4.  
**Estimated size:** Small  
**Verification:** mvn '-Dit.test=NotificationReadApiIT' verify; run frontend gate; run backend gate.

**Planned tests**

- `NotificationReadApiIT`
  - `AC_002_1_countsOnlyOwnUnread`
  - `AC_002_6_rejectsAnonymousWithMsg07`
  - `AC_003_1_filtersAndPagesInStableOrder`
  - `AC_003_2_returnsSnapshotAndMapsIssueSolutionKnowledgeGapAndBothProjectLinks`
  - `AC_003_8_rejectsMalformedAndOutOfRangeAndAnonymous`
  - `AC_007_1_isolatesListAndCountAcrossAccountsAndWorkspaces`

## Task 3: Mark one or all notifications read

**Story:** STORY-003, STORY-007  
**Feature:** notification-read-mutations  
**ACs:** AC-003.5, AC-003.6, AC-003.7, AC-003.8, AC-007.1, AC-007.5  
**Description:** Write POST OpenAPI shapes first and regenerate. Use conditional writes and capture changed recipient ids for Task 4. Check concurrent mark-one and mark-all, rollback and no-op behavior. Use the same Problem envelope for missing and foreign rows.  
**Files:** frontend/openapi/tsolve-api.yaml; frontend/src/shared/api/{index.ts,generated/}; backend/src/main/java/vn/tsolve/notification/{controller,repository,service,service/impl}/; backend/src/test/java/vn/tsolve/notification/NotificationReadMutationIT.java  
**Dependencies:** Tasks 1–2; shared API review. R1, R3.  
**Estimated size:** Small  
**Verification:** mvn '-Dit.test=NotificationReadMutationIT' verify; run frontend gate; run backend gate.

**Planned tests**

- `NotificationReadMutationIT`
  - `AC_003_5_keepsFirstTimestampOnRepeatAndRace`
  - `AC_003_6_updatesOwnUnreadAndReportsAffectedRows`
  - `AC_003_7_hidesForeignAndMissingIds`
  - `AC_003_8_requiresSessionOnWrites`
  - `AC_007_1_scopesBothMutations`
  - `AC_007_5_returnsSameProblemForMissingAndForeign`

## Task 4: Push unread counts across web replicas

**Story:** STORY-002, STORY-007  
**Feature:** notification-stream-api  
**ACs:** AC-002.6, AC-002.7, AC-002.8, AC-002.10, AC-007.1, AC-007.6  
**Description:** Write the stream OpenAPI contract first. Use SseEmitter and Workspace PostgreSQL LISTEN/NOTIFY, connect Tasks 1 and 3 after commit and validate shared session status per D3. Honor `X-TSolve-Background: 1` on stream requests without extending session idle time. Return 401 (MSG07) before starting SSE for an invalid session and close an open stream when its session ends. Verify two replicas plus worker, same Account UUID in two databases, local/cross-replica logout, rollback, reconnect, bounded payload and cleanup. Suppress one publish and verify D4 corrects the count within the AC-002.8 budget. Time each write from commit and verify Caddy through the platform handoff.  
**Files:** frontend/openapi/tsolve-api.yaml; frontend/src/shared/api/generated/; backend/src/main/java/vn/tsolve/notification/{controller,service,service/impl,config}/; backend/src/test/java/vn/tsolve/notification/NotificationStreamIT.java; owner handoffs for identity session check and infra/caddy/Caddyfile  
**Dependencies:** Tasks 1–3, identity session validation (D3), background session handshake contract (AC-002.10) and platform's Caddy edge handoff. R1, R4–R5.  
**Estimated size:** Medium  
**Verification:** mvn '-Dit.test=NotificationStreamIT' verify; run frontend gate; run platform Caddy acceptance against a replicated local stack; run backend gate.

**Planned tests**

- `NotificationStreamIT`
  - `AC_002_6_requiresWorkspaceSession`
  - `AC_002_7_emitsInitialCountAnd25SecondComments`
  - `AC_002_8_pushesWebAndWorkerCommitsAcrossReplicasWithinFiveSeconds`
  - `AC_002_10_returns401OnInvalidStreamHandshakeAndClosesEndedSessionsAcrossReplicas`
  - `AC_002_10_backgroundHandshakeAndReconnectPreserveSessionIdleTime`
  - `AC_007_1_scopesStreamToSession`
  - `AC_007_6_isolatesCountsAndPublishesRecipientIdsOnly`

## Task 5: Compose action emails and queue through the worker outbox

**Story:** STORY-001, STORY-005, STORY-007  
**Feature:** notification-action-email  
**ACs:** AC-001.3, AC-005.1, AC-005.2, AC-005.3, AC-005.4, AC-005.5, AC-005.6, AC-005.7, AC-005.8, AC-005.9, AC-005.10, AC-007.2, AC-007.4  
**Description:** Use N2 flags and the persisted snapshot for both email parts. Link Issue emails to `/issue-assist/<issueKey>` on the Workspace site and add “Open in Jira” when its key and a usable HTTPS Jira site are available. In both migrated review emails add “Update in Jira” before “Open in T-Solve” using `jiraIssueKey` and the same site checks. Keep the available T-Solve link when the Jira key or site is unusable. Omit the T-Solve button when its Workspace origin cannot be built. Use the target title in the subject brackets when the source ticket key is missing. Enqueue only after persistence commits. Assert that email failures and ineligible recipients leave the inbox intact and process the remaining recipients. Use existing Jobs/SMTP integration facilities for retry.  
**Files:** backend/src/main/java/vn/tsolve/notification/{dto,service,service/impl}/; backend/src/test/java/vn/tsolve/notification/{NotificationEmailOutboxIT.java,service/impl/NotificationEmailRendererTest.java}  
**Dependencies:** Task 1 and worker STORY-004; Workspace origin, Jira site and Working hours contracts. Use the Issue Assist detail route from the triage and fe-foundation handoff. R2, R6.  
**Estimated size:** Medium  
**Verification:** mvn '-Dtest=NotificationEmailRendererTest' test; mvn '-Dit.test=NotificationEmailOutboxIT' verify; run backend gate.

**Planned tests**

- `NotificationEmailOutboxIT`
  - `AC_001_3_replayDoesNotQueueAgain`
  - `AC_005_1_queuesOnceAfterCommitOnlyForEmailTypes`
  - `AC_005_6_logsOnlyTypeAndIdAndKeepsRow`
  - `AC_005_7_workerRetriesWithoutChangingInbox`
  - `AC_005_8_skipsAccountWithoutEmail`
  - `AC_007_2_queuesOnlyWithinCapturedWorkspace`
  - `AC_007_4_rechecksInactiveAccountBeforeQueue`
- `NotificationEmailRendererTest`
  - `AC_005_2_keepsLegacySubjectPhrasesWithSourceKeyOrTargetTitleAndBodyParity`
  - `AC_005_3_rendersSharedLayoutWithOptionalValues`
  - `AC_005_3_rendersBothReviewEmailButtonsInTheSharedLayout`
  - `AC_005_4_escapesValuesAndPreservesLineBreaks`
  - `AC_005_5_linksIssueEmailToWorkspaceIssueAssistDetail`
  - `AC_005_5_omitsTsolveButtonWithoutOrigin`
  - `AC_005_9_linksIssueEmailToUsableHttpsJiraSiteInBothParts`
  - `AC_005_9_omitsOpenInJiraForMissingServiceAccountNonHttpsSiteOrBlankIssueKey`
  - `AC_005_10_linksBothReviewEmailsToJiraBeforeTsolveUsingSolutionJiraIssueKey`
  - `AC_005_10_keepsAvailableTsolveLinkWithoutUpdateInJiraForMissingAccountNonHttpsSiteOrBlankKey`

Use distinct source ticket and Jira issue keys in the review fixtures. Assert button order in HTML and matching destinations in plain text for both outcomes.

## Task 6: Connect and verify notification producers

**Story:** STORY-001, STORY-005, STORY-007  
**Feature:** notification-sender-ports  
**ACs:** AC-001.1, AC-001.2, AC-001.3, AC-005.1, AC-005.3, AC-005.9, AC-005.10, AC-007.3  
**Description:** Use the master sender mappings, D1–D2 and the N4 due-date key. Route manually reported and review-triggered Needs update through the one committed repository event, and exercise both paths. Migrate review Reject and Request Changes from the legacy producer in one cutover and pass the Ticket's optional `jiraIssueKey` with the Solution target. Verify each queues a single email carrying “Update in Jira” before “Open in T-Solve” when both URLs can be built, with the fallback from AC-005.9–005.10. Coordinate the AC-010.7–010.8 changes with the ticket-review owner. Verify the knowledge-gap assignment, hand-over and reopening call sites (AC-004.2, AC-008.2 and AC-006.2) and project-integration's `JiraSyncFinished` default Resolver clearing call site (AC-020.3) against the master sender mappings. Exercise selection/access at the producer and end-to-end delivery in the notification test scope. Follow ADR-0004 for version IDs; tracker keeps TR8.  
**Files:** backend/src/main/java/vn/tsolve/{tracker,review,ticket,worker}/ at owning port call sites, review decision mail bridge and JOB-02; owner call-site handoffs for knowledge-gap, project-integration and identity; backend/src/main/java/vn/tsolve/integration/ for cross-module bridges; backend/src/test/java/vn/tsolve/notification/NotificationSenderPortsIT.java  
**Dependencies:** Tasks 1, 4 and 5. Use knowledge-gap AC-004.2, AC-006.2 and AC-008.2, project-integration AC-020.3 and identity AC-016.1–016.6 as owner integration contracts. Verify consumer mappings when building the bridge and exercise each owning call site as it becomes available. Coordinate owner changes, legacy email cutover and the proposed ticket-review AC-010.7–010.8 changes and existing sender regressions. R1, R6.  
**Estimated size:** Medium  
**Verification:** mvn '-Dit.test=NotificationSenderPortsIT' verify; run owning producer regressions in mvn verify; run backend gate.

**Planned tests**

- `NotificationSenderPortsIT`
  - `AC_001_1_senderPortsStoreMappedTargets`
  - `AC_001_1_knowledgeGapAssignmentAndHandoverStoreAssigneeNotifications`
  - `AC_001_1_knowledgeGapReopeningStoresNotificationForRetainedActiveAssignee`
  - `AC_001_1_defaultResolverClearingStoresNotificationsForProjectManagers`
  - `AC_001_3_replayedKnowledgeGapAndDefaultResolverEventsDoNotDuplicate`
  - `AC_005_1_knowledgeGapReopeningAndDefaultResolverClearingStayInApp`
  - `AC_001_2_senderRollbackDoesNotNotify`
  - `AC_001_3_repeatedDeadlineDoesNotDuplicate`
  - `AC_005_1_reviewCutoverQueuesExactlyOneEmail`
  - `AC_005_3_reviewCutoverUsesSharedLayoutWithBothAvailableButtons`
  - `AC_005_9_issueSenderOmitsOpenInJiraWithoutUsableSiteOrKey`
  - `AC_005_10_reviewCutoverPassesSolutionJiraIssueKeyAndKeepsButtonOrderAndFallback`
  - `AC_007_3_senderPassesOnlyNotificationSnapshot`

## Task 7: Run nightly retention in Active Workspaces

**Story:** STORY-006  
**Feature:** notification-retention  
**ACs:** AC-006.1, AC-006.2, AC-006.3  
**Description:** Validate configuration at startup and wire the nightly worker job. Use the midnight Vietnam-time schedule (D5). Capture one cutoff, delete only strictly older rows and continue on a Workspace failure. After commit, signal the distinct Account UUIDs whose unread rows were deleted.  
**Files:** backend/src/main/java/vn/tsolve/notification/{config,job,repository,service/impl}/; backend/src/main/resources/application.yml and public environment-variable example; backend/src/test/java/vn/tsolve/notification/{NotificationRetentionIT.java,config/NotificationRetentionConfigTest.java}  
**Dependencies:** Tasks 1 and 4, worker STORY-003 and recurring job wiring. R7.  
**Estimated size:** Small  
**Verification:** mvn '-Dtest=NotificationRetentionConfigTest' test; mvn '-Dit.test=NotificationRetentionIT' verify; run backend gate.

**Planned tests**

- `NotificationRetentionIT`
  - `AC_006_1_deletesOldReadAndUnreadInActiveWorkspacesOnly`
  - `AC_006_3_logsWorkspaceFailureAndContinues`
- `NotificationRetentionConfigTest`
  - `AC_006_2_defaultsAndRejectsInvalidSettingAtStartup`

## Task 8: Show the bell and newest five notifications

**Story:** STORY-002, STORY-003  
**Feature:** notification-bell  
**ACs:** AC-002.2, AC-002.4, AC-003.4  
**Description:** Mount the bell in the signed-in shell slot. Use generated count and five-row queries and the UI kit. Build reusable plain-text item rendering for all thirteen N2 sentences and shared notification MSW fixtures, handlers and reset. Expose the feature via its barrel and add the path registration for See all.  
**Files:** frontend/src/features/notifications/{components/NotificationBell*,components/NotificationItem*,hooks/,mocks/,index.ts}; FE Lead integration at frontend/src/{app/layout/AppShell.tsx,shared/routing/paths.ts,mocks/}  
**Dependencies:** Task 2 and FE Lead registration. R8.  
**Estimated size:** Small  
**Verification:** npm run test -- src/features/notifications/components/NotificationBell.test.tsx; run frontend gate.

**Planned tests**

- `NotificationBell.test.tsx`
  - `AC-002.2 renders hidden zero and capped badges in the shell`
  - `AC-002.4 shows newest five including read rows with See all and the empty state`
  - `AC-003.4 renders all thirteen type sentences with title sender text and age as plain text`

## Task 9: List, mark and open notifications

**Story:** STORY-003, STORY-004  
**Feature:** notification-list-and-actions  
**ACs:** AC-003.3, AC-003.4, AC-003.5, AC-003.6, AC-003.9, AC-004.1, AC-004.2, AC-004.3, AC-004.4  
**Description:** Register the all-signed-in route and implement URL filter/paging, loading/empty/error and retry states. Reuse the item and mark-one hook in both surfaces, add mark-all and verify error recovery and navigation, including the Issue, Solution, Knowledge gap and both Project paths from the bell and list. Test through route/target boundaries so the destination is responsible for access, including access revoked since send.  
**Files:** frontend/src/features/notifications/{pages/NotificationsPage*,components/,hooks/,mocks/,routes.ts,index.ts}; FE Lead integration at frontend/src/app/router/feature-routes.ts  
**Dependencies:** Tasks 2, 3, 8, target route handoffs and FE Lead registration. R1, R8.  
**Estimated size:** Medium  
**Verification:** npm run test -- src/features/notifications; run frontend gate; browser-check both surfaces with keyboard and narrow layouts.

**Planned tests**

- `NotificationsPage.test.tsx`
  - `AC-003.3 preserves filter and history with All default`
  - `AC-003.4 renders sender text and age safely`
  - `AC-003.5 posts the selected UUID`
  - `AC-003.6 posts mark-all and refreshes`
  - `AC-003.9 handles loading empty retry and failed writes`
- `NotificationLinks.test.tsx`
  - `AC-004.1 marks as read and opens each target path from the bell and list`
  - `AC-004.2 navigates on read failure`
  - `AC-004.3 reaches the destination access check`
  - `AC-004.4 shows an unlinked Knowledge gap item before the detail screen ships`

## Task 10: Keep the bell current through reconnect and sign-out

**Story:** STORY-002  
**Feature:** notification-bell-stream  
**ACs:** AC-002.3, AC-002.5, AC-002.9, AC-002.10  
**Description:** Mount one managed stream per shell, reconcile stream and REST responses, refresh the open dropdown and active list, and handle retry and auth. Use a shared fetch-based SSE transport with `X-TSolve-Background: 1` on every handshake. Stop reconnecting and invoke signed-out handling immediately on a 401 from the stream request. Use fake timers and controlled fetch responses for backoff and stream-only 401. Demonstrate real HTTP reconnect and session expiry through the deployed path.  
**Files:** frontend/src/features/notifications/{hooks/useNotificationStream*,components/NotificationBell*,mocks/}; FE Lead-owned fetch-based SSE integration in frontend/src/shared/api/  
**Dependencies:** Tasks 4, 8 and 9, shared transport review with the FE Lead and platform's Caddy edge handoff. R5, R8.  
**Estimated size:** Medium  
**Verification:** npm run test -- src/features/notifications; run frontend gate; browser-check stream reload, outage recovery and sign-out against real HTTP.

**Planned tests**

- `useNotificationStream.test.tsx`
  - `AC-002.3 accepts counts and refreshes open queries without reload`
  - `AC-002.5 retains count and retries failed REST on connect`
  - `AC-002.9 retries with capped backoff and applies fresh snapshot`
  - `AC-002.10 sends the background header on initial and retry handshakes`
  - `AC-002.10 stops reconnecting immediately on a stream-only 401 and uses signed-out handling`

## Task 11: Jira App removed (KAN-731, N2)
- Type `JIRA_APP_REMOVED` (email yes) and target `WORKSPACE` with the link `/workspace-settings?tracker=jira`, in the backend enums, `NotificationLinks`, the API contract and the web sentences.
- Tests: persistence round trip, mapper link, email outbox, bell sentence, opening the notification.
- Done: `mvn verify` and the frontend checks green.
