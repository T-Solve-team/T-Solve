---
module: tracker
feature: jira-gateway-bearer
task: 20
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
---

# Review: tracker — Task 20: Every Jira call through the gateway with Bearer (KAN-344)

## Summary
Independent review of code already on main (PR #263, with the follow-up #265 on the workspace side), judged against spec.md (AC-012.9, AC-013.10, AC-013.12) and the current code. The change is live and extended, not superseded: every later Jira operation (comments, issue state, countdown, assign, link, project search, roles) goes through the same `JiraClient.http(account)`, so the later iterations also depend on it. AC-012.9 holds: one gateway base URL, `Authorization: Bearer <token>`, no Basic, no email. All targeted tests pass. One test gap is Low. A security pass was done because the change handles a credential and builds a URL from stored data; no security finding. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `JiraAccount(siteUrl, cloudId, apiToken)` with `toString()` showing only the site (`JiraAccount.java`). `JiraClient.http` (JiraClient.java:660-673) rejects a cloud id that is not a canonical lower-case UUID and a blank token with `JiraUnavailableException(0)` before any request, then builds `https://api.atlassian.com/ex/jira/<cloudId>` with `setBearerAuth(token)` and `Accept: application/json`. No `Authorization: Basic`, no email anywhere in `src/main/java/vn/tsolve/tracker` |
| Completeness | pass | AC-012.9, AC-013.10 (5 s connect / 10 s read kept: constructor `JiraClient(Duration, Duration, String)`, test with reflection on the request factory), AC-013.12 and AC-013.13 (errors keep only the HTTP status, `call()` never copies Jira's body or the token) |
| Correctness | pass | 308/308 pass in surefire and failsafe; `JiraClientTest` 79/79 plus the four other JiraClient test classes |
| Integration | pass | `TicketTrackerClient` signatures take `JiraAccount`; `SuggestionCommentServiceImpl` and `TrackerProjectServiceImpl` use `JiraServiceAccount.current()`; the other modules that build a `JiraAccount` (chatbot, ticket, jiraapp) use their own clients with the same Bearer scheme |

### Stage 1: acceptance criteria
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-012.9 gateway URL, Bearer, no Basic | PASS | JiraClientTest `sendsTheScopedTokenAsBearerToTheGatewayWithoutBasicAuth_AC_012_9` asserts the exact URL and `containsExactly("Bearer secret-token")` with no `Basic`; all other JiraClientTest cases expect the gateway URL |
| 2 | Malformed cloud id / path injection refused without a call | PASS | JiraClientTest `reportsMalformedCloudIdAsUnavailableWithoutACall_…` (5 cases: not a UUID, `/../admin`, `?x=1`, empty) |
| 3 | AC-013.10 same 5 s / 10 s timeouts | PASS | JiraClientTest timeout test (`ReflectionTestUtils` on the request factory: 3000/7000 ms for 3 s/7 s arguments); default values in the `@Value` constructor are `5s` and `10s` (JiraClient.java:77-78) |
| 4 | AC-013.12 / 013.13 no token in logs, exceptions or DTO text | PASS | JiraClientTest `.hasMessageNotContaining(account.apiToken())`; SuggestionCommentServiceImplTest `.doesNotContain("secret-token")` on captured output; TrackerProjectServiceImplTest synthetic secret markers |
| 5 | Existing comment and project tests on the new base URL | PASS | All JiraClientTest comment and project cases use `https://api.atlassian.com/ex/jira/<cloudId>` |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-012 STORY-013`: **11/22 criteria shown as having a test**. The 11 `✗` rows (AC-012.9 and AC-013.1 to AC-013.10) all say "ambiguous: also workspace": the `workspace` module's spec uses the same ids, and no module.md `paths` tell the tool whose test is whose. They are not missing tests: the tracker tests carry the ids, as the evidence above shows (JiraClientTest, TrackerProjectServiceImplTest, JiraClientCountdownTest, JiraClientIssueLinkTest, JiraClientIssueStateTest). AC-012.1–012.8, 013.11, 013.12 and 013.13 are ✓. Fix is in the harness (finding 2), not in this code.

## Issues
No Critical, no High, no Medium.

1. **Low** — no test pins `JiraAccount.toString()` (`backend/src/main/java/vn/tsolve/tracker/dto/JiraAccount.java`) to "site only", nor the blank-token branch of `JiraClient.http` (JiraClient.java:662-665; the malformed cloud id branch is tested). The record's default `toString` would print the token if someone removed the override. Fix: a two-line test `assertThat(new JiraAccount("https://a", CLOUD_ID, "secret-token").toString()).doesNotContain("secret-token")` and a parameterized blank-token case.
2. **Low (harness)** — `sdd.ts trace` cannot attribute AC-012.9 and AC-013.1–013.10 to the tracker because both specs use the same ids; add `paths` to the tracker and workspace module.md files so `trace` reports 22/22. No code change.
3. **Low** — no session log for Task 20 in `05-implementation/tracker` (the work came in through PR #263 and its commit body). Not a code defect.

## Assumptions made
- The `workspace` half of KAN-344 (task 10 of that module, same PR) is outside this review; the tracker only needs `JiraServiceAccount.current()` to return the three fields, which its tests stub.

## Test Report
Targeted run on main f6fcd12c: 308 run, 0 failures per plugin. Details are in `task-20-jira-gateway-bearer-test-report.md`.
