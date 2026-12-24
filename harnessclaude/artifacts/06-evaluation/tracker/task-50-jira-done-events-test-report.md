# Test Report: tracker — Task 50: Done events (jira-done-events)

**Date:** 2026-12-23 · **Reviewer:** harnessclaude-reviewer · **Iteration:** 3 · **Attempt:** 1 · **Code:** 33fe061a, evaluated at 2ed9a1ae

## Where the tests ran
**On GitHub CI, not locally.** The reviewer ran no Maven or frontend command on this machine (local rule). The figures below come from the job logs, read with `gh`.

PR 676, run 51116812941, head 2ed9a1ae. CI checked out d7fb2b6f, the merge of 2ed9a1ae into main cb0cd9cd, which the branch already contains.

| Job | Result | Tests run / failures / errors / skipped |
|-----|--------|------------------------------------------|
| backend-tests (unit), with `spotless:check` | success | 5501 / 0 / 0 / 0 |
| backend-tests (it-other-a) | success | 537 / 0 / 0 / 0 |
| backend-tests (it-other-b) | success | 1091 / 0 / 0 / 0 |
| backend-tests (it-keycloak-a) | success | 105 / 0 / 0 / 0 |
| backend-tests (it-keycloak-b), attempt 1 | **failure** | 184 / 0 / 1 / 0 |
| backend-tests (it-keycloak-b), attempt 2 | success | 190 / 0 / 0 / 0 |
| frontend-checks, frontend-tests, infra | skipped | the PR changes no file there |

## First-attempt failure
`KeycloakSignInEndToEndIT.startStack:95` failed with `ContainerFetchException`: the test's Docker image could not be built, because `mvn -q -B -f /src/pom.xml package` inside the image build returned code 1. The error came during container start, before any test of that class ran. The log lines read do not show why that inner build failed. The same commit passed on the rerun (that class 7/7), and this task touches no sign-in or Keycloak code, so it is judged unrelated.

## Classes that cover this task (from the logs)
- IssueStatusChangesImplTest: 11 run, 0 failed (unit)
- IssueAssistServiceImplTest: 23 run, 0 failed (unit)
- IssueStatusListenerTest: 2 run, 0 failed (unit)
- SolutionUseTrackerListenerTest: 9 run, 0 failed (unit)
- IssueUpdatedServiceImplTest: 17 run, 0 failed (unit)
- IssueEmbeddingRepositoryIT: 7 run, 0 failed (it-other-b)
- SolutionUseTrackerListenerIT: 5 run, 0 failed
- SuggestionResultRepositoryIT: 40 run, 0 failed
- IssueAssistQueryIT: 6 run, 0 failed

Coverage: not measured.

## Acceptance Criteria → Tests
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-019`: 4/4 acceptance criteria have a test.
```
✓ AC-019.2  recordsAReopenWithinZDaysOfASolvedCloseAsAWrongSuggestion_AC_019_2_AC_019_3
✓ AC-019.3  same test, and aReopenAfterNoResponseIsNotAWrongSuggestion_AC_019_3
✓ AC-019.6  recordsNothingAfterZDays_AC_019_6_E123, recordsNothingForAnIssueNotClosedByTsolveOrAlreadyReopened_AC_019_6_E124
✓ AC-019.7  expiresTheAnswerLinksAndPublishesWhenTheIssueMovesIntoDone_TR3_AC_019_7,
            publishesWhenTheIssueMovesIntoDoneWithoutASuggestion_AC_019_7, publishesWhenAnswerLinkExpiryFails_AC_019_7_E127
✓ triage AC-009.6 (row 128)  rejectsMalformedFiltersWithTheirMessageCodes_AC_009_6
```

## Failures
None on the final attempt. One on attempt 1, described above.
