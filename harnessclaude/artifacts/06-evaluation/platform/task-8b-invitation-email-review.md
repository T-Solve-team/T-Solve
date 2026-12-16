---
module: platform
feature: invitation-email
task: 8b
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: tsolve-code-reviewer (Opus)
iteration: 1
---

1. Verdict: approve (pass), attempt 1. PR #574 at 919ccf88 meets identity AC-010.11 and platform AC-013.17 and AC-013.18 for Task 8b. No email address reaches a log line, a handler exception or `jobrunr_jobs`. The lookup refuses an unbound or different Workspace, and the company name is HTML-escaped.
2. Findings: 0 blocking, 5 minor (below). Finding 1 is a one-line test change, and I recommend doing it on this PR before merge.
3. CI (`gh pr checks 574`, run 49583962156): frontend, changes, gitleaks and pr-title pass. All 5 backend-tests jobs (unit, it-keycloak-a/b, it-other-a/b) were still pending (queued, 0 s) when I finished. Re-read them before merging.
4. Spec-vs-test gaps: none blocking. Every test names its AC or edge and asserts the behaviour. The 8a "no email" check is now real in U1, IT1 and IT2: a real address goes in through the lookup, and the tests assert it is absent from the output, from `jobasjson` and from `@`. One gap remains: in U5 the cause-stripping path can't fail (finding 1).
5. For the next card: `progress.json` has no `invitation-email` feature for platform, so register it before any status change (proposed: `passing`). The walkthrough in tasks.md:1439 "Done when" (outbox row and the mail in the catcher) is not reported done. Judgment calls: where the identity class lives (finding 3, move or plan fix), and the subject-validity gap for odd company names (finding 2, needs an edge row or a rule).

---

# Review: platform + identity — Task 8b invitation-email (PR #574)

- Reviewer: tsolve-code-reviewer (Opus), 2026-12-15, attempt 1
- Range: `origin/main...feat/KAN-256-platform-invitation-email`, i.e. e12d1324..919ccf88 (4 commits). The worktree is clean, and HEAD equals the PR head (919ccf88). The developer's verify ran on the uncommitted state that became these commits, and only a harness doc commit came after it.
- Inputs: tasks.md "Task 8b"; identity spec AC-010.11 and its Interface Contracts line; platform spec AC-013.15, .17, .18 and the `AccountEmailLookup` contract; hand-offs 8b, 8b-qa, 8b-qa-step2 and 8a-review; 3 production files, 4 test files, and the design.md and tasks.md diffs.

## Stage 1: spec compliance

| AC / edge | Status | Evidence |
|---|---|---|
| AC-010.11 returns the Account's email in the bound Workspace, any status | PASS | `AccountEmailLookupService.java:22-32` (findById, no status filter). I1: ACTIVE and DEACTIVATED both return their address |
| AC-010.11 throws without Account data: unbound, mismatch, unknown | PASS | `:23-31` uses fixed messages. `PlatformTenantScope.currentWorkspaceId` calls `requireWorkspaceId`, which throws `NoTenantException` when unbound. I2 checks 5 cases (unbound, BETA bound, unknown id, other tenant's id, null), and the message chain holds no email and no name |
| AC-010.11 changes nothing, logs no email | PASS | I1 compares an `app_user` snapshot before and after and checks that the added output has no `email-lookup.test` and no `Ada Lookup` |
| AC-010.11 used only by the invitation job | PASS (review) | The only caller of `emailOf` is `FirstAdminInvitationJobHandler.java:66` (grep over `src/main`) |
| AC-013.17 email tells the site address and to sign in with Google | PASS | `FirstAdminInvitationJobHandler.java:90-104`. U1 checks the exact subject and text lines, U2 checks HTML lines plus exactly one link to the site address, and IT1 checks the stored `email_outbox` row |
| AC-013.17 job carries only ids | PASS (8a, unchanged) | IT1/IT2 assert again that `jobasjson` has no address |
| AC-013.18 failure logged without the address | PASS | WARN `:72-76` logs the ids and the exception type only. U1, U4-U7, IT1 and IT2 check the output has no address |
| AC-013.18 worker retries the job | PASS | U4-U7: the handler throws. IT2: the first lookup throws, the second succeeds, a `FailedState` is in the history, the final state is `SUCCEEDED`, and there is exactly one outbox row |
| AC-013.18 a mail that cannot be sent is retried | Out of diff | Worker outbox, `EmailOutboxIT` (worker AC-004.7, .11) |
| Edge 62 (no email in job, logs, stored messages) | PASS, one weak path | U1, U6, IT1 and IT2. U5's cause path can't fail (finding 1) |
| Edge 71c (lookup, catalog or template failure: job fails, ids-only logs) | PASS | U4, U6, U7 (blank `""` and `"   "`), IT2 |
| Edge 71d (company name HTML-escaped) | PASS | `:100` `HtmlUtils.htmlEscape`. U3 uses `Bluefin & Co <b>demo</b> "x"`: escaped in the HTML, raw in the subject and text |
| Q1 = A (no `ProvisioningPortsCheck`) | PASS | No `ProvisioningPortsCheck` change. tasks.md:1378-1380 records the decision |
| Q2 = A (blank template fails at run time) | PASS | `:83-86`. The message names `TSOLVE_SITE_ORIGIN_TEMPLATE`, the call order is catalog, then template, then lookup, so the email is never read on a config error |

EXTRA: a template without `{slug}` also fails (`:84`). It is consistent with `AnswerLinkBuilder` and `KeycloakWorkspaceSignInProvisioner`, so it is acceptable. Trailing slashes are stripped (`:87`); that is untested and harmless.

## Stage 2: quality and security

Impact: the handler is now `@ConditionalOnProperty(tsolve.worker.enabled=true)`. The only other user is `JobRunrInvitationJobQueue.java:30`, and it reads only the `TYPE` constant, so web and `ops` still queue. The worker profile (`application-worker.yml`) runs the same application, so the identity bean, `AccountRepository` and `PlatformTenantScope` exist there (as for `JiraSyncJobHandler`). `InvitationJobQueueIT` IT1 lost its worker half, and InvitationEmailIT IT1 keeps every assertion from it, so no coverage is lost.

Security (personal data; STRIDE info disclosure and elevation):
- Logs: INFO and WARN hold the two ids and an exception type only. The identity lookup logs nothing.
- Exceptions and `jobrunr_jobs`: `InvitationNotQueuedException` has a fixed message plus the type, with no cause and suppression off. The real `EmailOutboxServiceImpl.queue` already maps `DataAccessException` to an `EmailOutboxUnavailableException` with no message, so the handler's wrap is defence in depth.
- Tenant isolation: the lookup refuses an unbound or different Workspace before the repository opens a transaction (I2). The handler passes the bound id, so in production the check always matches.
- HTML: the company name and the site address are escaped. The site address is the config template plus an RFC 1123 site name, so `href` cannot carry a `javascript:` scheme unless the operator config itself is hostile.
- No secrets in the diff. No dependency change, so no audit.
- Critical/High: 0.

## Findings (all minor, ranked)

1. `backend/src/test/java/vn/tsolve/platform/FirstAdminInvitationJobHandlerTest.java:141`: U5's outbox double throws `"the Jobs database is unreachable"`, which holds no address. So the cause-stripping in `FirstAdminInvitationJobHandler.java:71-78` is not tested: replacing the catch with `throw failure;` keeps all 8 tests green. This was the 8a finding-3 path (JobRunr stores the message). Fix: make the double throw a message that carries the address, for example `new IllegalStateException("Failing row contains (" + ADMIN_EMAIL + ")")`, and optionally assert that `thrown` is an `InvitationNotQueuedException` with a null cause.
2. `backend/src/main/java/vn/tsolve/platform/service/impl/FirstAdminInvitationJobHandler.java:91`: `WorkspaceRules.java:86-91` accepts a company name of 1 to 200 code points with inner control characters. But the outbox refuses a subject over 255 UTF-16 chars or one with a line break (`EmailAddressRules.java:15-16`). Two cases break it: a name with an inner newline, or one with more than 23 astral characters (each counts as two UTF-16 chars, so at 200 code points the subject passes 255). Then every run throws `InvalidOutboundEmailException`, JobRunr retries until it gives up, and the invitation is never sent. The spec does not say what should happen. Fix: collapse whitespace and control characters in the subject's name (or reject them in `WorkspaceRules`), add edge row 71e, and add a test. Only an allow-listed Operator supplies the name, so the risk is low.
3. `backend/src/main/java/vn/tsolve/identity/account/AccountEmailLookupService.java:10`: tasks.md:1377, 1424, 1430 and 1433 name `identity/service/impl/AccountEmailLookupImpl.java` and `identity/AccountEmailLookupImplIT.java`. `backend/AGENTS.md` §3 puts implementations in `service/impl/` and keeps `*Service` for interfaces. The newer identity port implementations follow that rule (`DepartmentNamesImpl`, `AccountDirectoryImpl`, `AccountActivityReaderImpl`); only the sibling `AccountFirstAdminCreator` sits in `account/`. Fix (recommended): rename and move the class to `identity/service/impl/AccountEmailLookupImpl.java`. No test imports the class, and the IT can stay next to the `hasSignedIn` IT. Otherwise, a plan-wording card. The difference does not affect behaviour.
4. `backend/src/main/java/vn/tsolve/platform/service/impl/FirstAdminInvitationJobHandler.java:21`: the Javadoc says "a retry cannot send twice". But if the outbox insert commits and JobRunr then fails to record `SUCCEEDED` (a Jobs DB blip or a worker crash), the job runs again and queues a second row. Fix: reword it to "a failure before the queue call queues nothing", or note at-least-once delivery in edge 71.
5. `backend/src/test/java/vn/tsolve/platform/InvitationEmailIT.java:195`: the worker IT uses a lambda `AccountEmailLookup`, and `AccountEmailLookupIT` runs in the web context. So no test wires the real identity bean into the worker handler. Fix: no new test needed. Do the tasks.md:1439 walkthrough (local stack, outbox row, mail in the catcher) before closing the task.

## Assumptions made

- The card says to write only this file. So no file was written under `harnessclaude/artifacts/06-evaluation/platform/`, and no `sdd.ts feature` status was changed. Proposed status: `invitation-email` → `passing`, once the feature is registered in `progress.json`, where it is missing.
- I did not review the email wording (Hiếu's draft), only that the code and the tests agree on it. They do: U1, U2 and IT1 match tasks.md:1399-1407.
- Finding 2 is classed as minor because the spec is silent and the input comes from an allow-listed Operator.

## Test report

- `mvn -B test -Dtest=FirstAdminInvitationJobHandlerTest`: Tests run 8, Failures 0, Errors 0, BUILD SUCCESS.
- `mvn -B verify -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=InvitationEmailIT,AccountEmailLookupIT,InvitationJobQueueIT`: Tests run 6 (2 + 2 + 2), Failures 0, Errors 0, BUILD SUCCESS. Times: AccountEmailLookupIT 42.5 s, InvitationEmailIT 34.6 s, InvitationJobQueueIT 5.1 s.
- `bun harnessclaude/hooks/sdd.ts trace platform STORY-013`: AC-013.15 ✓, AC-013.17 ✓ (handler test, InvitationEmailIT, InvitationJobQueueIT, JobRunrInvitationJobQueueTest, WorkspaceProvisioningIT), AC-013.18 ✓ (same five). The ✗ rows (AC-013.7-10, .12, .27-31) are outside Task 8b.
- `bun harnessclaude/hooks/sdd.ts trace identity STORY-010`: AC-010.9 ✓, AC-010.10 ✓, AC-010.11 ✓ (AccountEmailLookupIT).
- The full verify was not re-run (per the card). The developer's result was `mvn spotless:check test`: 5058 tests, 0 failures. CI is on line 3.
