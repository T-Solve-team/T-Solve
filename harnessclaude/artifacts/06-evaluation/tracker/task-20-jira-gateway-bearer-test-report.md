# Test Report: tracker — Task 20: Every Jira call through the gateway with Bearer (jira-gateway-bearer)

**Date:** 2026-12-13 · **Reviewer:** tsolve-code-reviewer · **Code:** main f6fcd12c

## Commands and totals
Run by the reviewer on 2026-12-13 in `D:/T-Solve/.claude/worktrees/kan-544-eval2/backend` (Docker up), one targeted Maven run for the three features of this evaluation:

1. `mvn -q verify -Dtest=<19 classes> -Dit.test=<19 classes> -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false`. Exit 0. The patterns override the default includes, so surefire and failsafe each ran every class: **308 run, 0 failures, 0 errors, 0 skipped per plugin** (counted from the TEST-*.xml files).
2. `mvn -q spotless:check`. Exit 0 (ratcheted to changed files; this worktree has none, so it proves little).
3. `bun harnessclaude/hooks/sdd.ts trace tracker STORY-012 STORY-013`. 11/22 shown ✓; the other 11 are "ambiguous: also workspace" (same ids in another module's spec), not missing tests.

Coverage: not measured; the spec sets no threshold.

## This task's test classes (same counts in surefire and failsafe)
- JiraClientTest: 79 run, 0 failed
- JiraClientCountdownTest: 24 run, 0 failed
- JiraClientIssueLinkTest: 25 run, 0 failed
- JiraClientIssueStateTest: 31 run, 0 failed
- JiraClientProjectSearchTest: 3 run, 0 failed
- JiraClientRolesTest: 3 run, 0 failed
- SuggestionCommentServiceImplTest: 6 run, 0 failed
- TrackerProjectServiceImplTest: 37 run, 0 failed

## Acceptance Criteria → Tests
```
✓ AC-012.1–012.8, AC-013.11–013.13  (tracker tests, see trace)
? AC-012.9, AC-013.1–013.10  trace says "ambiguous (also workspace)"; tracker evidence:
    JiraClientTest.sendsTheScopedTokenAsBearerToTheGatewayWithoutBasicAuth_AC_012_9
    JiraClientTest.readsProjectAndStatusesThroughTheGateway_AC_013_1_AC_013_10_AC_012_9
    JiraClientTest.reportsMalformedCloudIdAsUnavailableWithoutACall_AC_013_7_AC_013_8_BUG_208
    TrackerProjectServiceImplTest (AC-013.x cases)
```

## Failures
None.

## Notes
- No flaky test seen; nothing was re-run.
- Untested branches (Low): blank token with a valid cloud id, and `JiraAccount.toString()` hiding the token (review finding 1).
