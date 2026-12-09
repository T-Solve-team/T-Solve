---
module: tracker
feature: issue-assist-ports
task: 25
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: tracker — Task 25: Ports, inline defaults and the notification bridge

Range: PR #482, branch `feat/KAN-544-tracker-issue-assist-ports` at `50737af0`, backend only.

## Summary
The ports, the consumer helper `IssueAssistPorts` and the bridge match the design and the N2 catalogue. No stand-in
class, no `@ConditionalOnMissingBean`, tracker imports nothing from notification, the IT boots the real context. Five
Low findings, none blocking. Proposed status: `passing`. Verdict: pass (MERGE).

## Checks requested
| Check | Result | Evidence |
|-------|--------|----------|
| Port names/shapes vs owners | PASS | `AutoCloseSettings.of(UUID)` + `AutoClose(boolean,int,int)`; `ProjectResolvers` 3 methods; `ResolverJiraAccounts.jiraAccountId(UUID)` returns `Optional<String>`; `AutomaticCommentPoster.post(UUID)`. All as the design table. One addition: finding 1 |
| Inline defaults | PASS | `IssueAssistPorts.java:25` `new AutoClose(false, 8, 16)`; Resolvers and PMs from `ProjectRoles` (`:55`, `:60`); default Resolver empty (`:65`); Jira id empty (`:70`); poster logs only (`:79`) |
| No stand-in, no `@ConditionalOnMissingBean` | PASS | grep over `tracker/` and the bridge: none |
| `IssueAssistPorts` package-private, not a port | PASS | `class IssueAssistPorts` (`:23`) implements nothing; IT asserts `isNotInstanceOf` all four ports |
| Bridge type/target/key vs N2 and merged notifiers | PASS | `ISSUE_HANDED_OVER` / `ISSUE_ACTION_FAILED`; `NotificationTarget(ISSUE, issueKey, title, issueKey, issueKey, projectKey)`: N2 says targetId is the Jira key for ISSUE; the last slot is `projectName`, filled with the project key as the design and `ReviewDeadlineNearNotifier` do; title falls back to the key (design); `NotificationTexts.fit` as in `NeedsUpdateNotifier`; `Set.copyOf` as in both notifiers |
| No recipients: nothing sent | PASS | `send` returns first on null or empty (`:49`); test asserts no call and no log |
| Never throws | PASS | everything after the empty check is in `try/catch RuntimeException` (`:54-68`); two tests with a throwing service |
| Logs only type, key, count | PASS | `:63-67`; tests assert no title, text, email, event key, no throwable |
| IT boots the full context | PASS | `@SpringBootTest`, `PostgresTestBase`, 15 s, `Tests run: 1`; asserts none of the four port beans exists and one `IssueAssistNotifier` (the bridge); `IssueAssistPorts` answers all defaults, `ProjectRoles` against real rows in the tenant |
| Module boundaries | PASS | no `notification` import in `tracker/`; bridge in `vn.tsolve.integration`; tracker uses identity only through `ProjectRoles` (a `service/` interface) |
| Test names, AC id last | PASS | all 17 end in `_AC_nnn_n`; the IT in `_E106_AC_018_3_AC_021_2` |
| `backend/AGENTS.md` | PASS | no wildcard imports, SLF4J, no `System.out`, `spotless:check` passes. The helpers are unused until Tasks 26+ ("no unused code"), accepted: the card asks for them |

## Criteria
| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-018.3 (off 8/16 default), AC-021.1/021.2/021.5 (bridge, recipients, no throw) as specified; AC-021.7 (log content) holds |
| Completeness | pass | All nine files of Task 25's list and its three test files; workspace ports left to Task 32 as the card says |
| Correctness | pass | 17 unit + 1 IT, 0 failures; Spotless pass |
| Integration | pass | Port shapes equal the design table; one deviation, finding 1 |

## Issues (all Low, none blocks)
1. `IssueAssistNotifier.java:9-13`, `IssueAssistNotificationBridge.java:33-36` — the design table has only the 3-argument `handedOver`; a 4-argument overload with `text` was added (needed for OD2's "No Resolver is assigned yet" text). The right call, but the design table does not show it, and the bridge re-implements the default method for no reason. Fix: add the overload to the design table; delete the bridge's 3-argument override.
2. `IssueAssistReasons.java:31-35` — five `Countdown stopped` sentences (`ISSUE_NOT_OPEN`, `REPORTER_COMMENTED`, `RESOLVER_ASSIGNED`, `RESOLVER_COMMENTED`, `PRIORITY_URGENT`) are timeline stop reasons, never a notification text (only ISSUE_ACTION_FAILED / HANDED_OVER carry `reasonText`); these, plus `JIRA_UNAVAILABLE` and `ASSIGNEE_NOT_IN_TSOLVE`, are untested (`IssueAssistPortsTest.java:313-328`). Fix: drop the stop-reason sentences until a task needs them, or test them.
3. `IssueAssistNotificationBridge.java:55-57` — a missing issue key is signalled by throwing and catching an `IllegalArgumentException` in the same method; the warn then logs issue `null`. Fix: an early `if` that logs once and returns; same observable behaviour.
4. `IssueAssistNotificationBridgeTest.java` — no test of a text over 1000 characters (`NotificationTexts.fit`) and none that the real `NotificationService` accepts the ISSUE target. Fix: add the first as a unit test; the second belongs to Task 27's IT.
5. `IssueAssistPorts.java:79` — the poster default logs the suggestion id when `issueKey` is null; the design row says "issue key only". Ids are allowed by AC-021.7, so harmless. Fix: none needed.

## Traceability
```
  ✓ AC-018.3  IssueAssistPortsTest, IssueAssistContextIT
  ✗ AC-018.8  no test (Task 35)
  ✓ AC-021.1  IssueAssistPortsTest, IssueAssistNotificationBridgeTest
  ✓ AC-021.2  IssueAssistPortsTest, IssueAssistNotificationBridgeTest, IssueAssistContextIT
  ✗ AC-021.3, AC-021.4  no test (Tasks 27, 28)
  ✓ AC-021.5  IssueAssistPortsTest, IssueAssistNotificationBridgeTest
  ✓ AC-021.6  Task 24 tests
  ✓ AC-021.7  IssueAssistPortsTest, IssueAssistNotificationBridgeTest (and Task 24 tests)
```
From `sdd.ts trace tracker STORY-018 STORY-021`; the open rows belong to later tasks.

## Test Report
- `mvn -o test -Dtest=IssueAssistPortsTest,IssueAssistNotificationBridgeTest`: exit 0, 17 tests.
- `mvn -o test -Dtest=IssueAssistContextIT`: Tests run 1, Failures 0, BUILD SUCCESS (15.2 s).
- `mvn -o spotless:check`: BUILD SUCCESS.
- Full verify not re-run: the change adds only new files; the PR's CI runs the rest. See `task-25-issue-assist-ports-test-report.md`.
