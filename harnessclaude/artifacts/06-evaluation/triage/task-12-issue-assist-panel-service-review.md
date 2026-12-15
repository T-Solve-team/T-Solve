---
module: triage
feature: issue-assist-panel-service
task: 12
verdict: pass
attempt: 2
date: 2026-12-15
reviewer: "OpenAI Codex gpt-6.3-astra"
iteration: 1
---

# Review: triage — Task 12: Issue Assist panel service (KAN-554 part 1, triage)

## Summary
BUG-473 and BUG-474 are fixed in `39860991`. A hidden or missing result now returns an empty Optional and the read transaction commits. The panel reads the stored Ask flag even when ASSIST_OFF wins classification.

This verdict covers the triage portion of `cc84f99e` and the fixes to `detail` and `detailPath`. It applies the Task 12 part 1 scope (`iteration-1/tasks.md:289–314`) and the BUG-472 decision accepting the signed-in principal and reduced projection. The remaining STORY-012 contract and Jira App implementation are outside this verdict.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | **AC-012.1 (part 1)** passes. `IssueAssistPanelImpl.java:17–46,54–56` projects the first COMMENTED timestamp, stored comment id, confidence, a best Ticket id only for a matching visible TICKET, and `askedFirst` from the row. `SuggestionResultRecord.java:76–84,148–158` maps the tracker’s fields read-only. Changeset `087-tracker-issue-answers.sql:9` defines `asked_before`. **AC-012.3** passes. Lines 49–52 of the panel implementation encode the key as one UTF-8 path segment. The test checks space and slash. |
| Completeness | pass | **AC-012.2 (detail)** passes. `IssueAssistServiceImpl.java:143–157` shares the same visibility predicate and key lookup between web and panel. Only the web method converts absence to 404 MSG04. The panel returns empty for hidden and missing keys. All three part 1 criteria have behavior tests. The account-id overload, extended detail flags, duplicate and wrong-mark operations and refusal mapping remain outside this decision under BUG-472. |
| Correctness | pass | **BUG-473** passes. `IssueAssistServiceImplTest.java:223–253` verifies no second unscoped lookup and exercises both empty outcomes through Spring transaction proxies. The mocked JDBC connection commits and no source or timeline calls follow. **BUG-474** passes. `IssueAssistPanelImplTest.java:74–81` checks both stored boolean values with the same ASSIST_OFF reason. Lines 49–72 and 83–102 cover the projection, missing data, encoding and restricted Ticket. |
| Integration | pass | `IssueAssistLookup.java:8–12` carries the checked row and its web detail together. Both services use read-only transactions. No web exception crosses the shared lookup for absence. `SuggestionResultRecordRepository.java:73–79` combines Project and reporter visibility. The panel exposes no restricted Ticket id, performs no write and logs no issue text. `IssueAssistPanelReader.java:44` calls the principal-based method. All ten web controller regression cases passed. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace triage STORY-012` exited 0.

```
  ✓ AC-012.1  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java
  ✓ AC-012.2  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java, backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java
  ✓ AC-012.3  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-012): 3/3 acceptance criteria have a test
```

All three IDs have behavior checks within the agreed part 1 scope. No MISSING finding. BUG-472 is Won’t fix by decision. This result does not certify the later STORY-012 actions or extended response. The AC-004.5 warning refers to fe-foundation in `frontend/src/features/triage/pages/TriageHistoryPage.test.tsx:10` and falls outside this review.

## Issues
1. **Informational · Ticket visibility dependency.** `backend/src/main/java/vn/tsolve/triage/service/impl/IssueAssistServiceImpl.java:298–303` defaults to an empty openable set. No production `SourceTicketAccess` provider was found, so `IssueAssistPanelImpl.java:35–46` currently returns a null best Ticket id even for a viewer who could otherwise open it. This is the planned TP3 fallback. When the ticket-repository provider lands, wire it to the port and exercise one permitted and one restricted Ticket through the panel. Keep the current default for absent providers.

## Test Report
`mvn -q test -Dtest='IssueAssistPanelImplTest,IssueAssistServiceImplTest,IssueAssistControllerTest'` in `backend/` exited 0. 36 passed (6 panel, 20 shared service and 10 controller), 0 failures, 0 errors, 0 skipped. No part 1 AC is IT-only. Docker was unavailable. `IssueAssistQueryIT` covers the underlying visibility query, and there is no dedicated panel IT. See the [test report](task-12-issue-assist-panel-service-test-report.md).
