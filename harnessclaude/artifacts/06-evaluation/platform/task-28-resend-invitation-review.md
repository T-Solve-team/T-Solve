---
module: platform
feature: resend-invitation
task: 28
verdict: pass
attempt: 1
date: 2026-12-17
reviewer: tsolve-code-reviewer (Opus)
iteration: 2
---

1. Verdict: pass, attempt 1. The uncommitted Task 28 diff in `T-Solve-wt-KAN-521` meets AC-013.10, .13, .17, .18, .27, .28 and .29 and edges 62, 95 and 96. A resend asks `hasSignedIn` inside `runIn` and then calls the queue port once. It changes nothing else and never prints or logs the email.
2. Files: this review and `task-28-resend-invitation-test-report.md`, both in `harnessclaude/artifacts/06-evaluation/platform/`.
3. Checks: the targeted `mvn verify` (JobRunrInvitationJobQueueTest; ResendInvitationIT and OpsRunnerIT) gave 8 unit and 49 IT tests, 0 failures. `spotless:check` ran and the build passed in 42.6 s. `trace` covers 29/31; only AC-013.30 and .31 have no test, and they belong to Task 29. There is no PR yet, so there is no CI result.
4. Findings: 0 critical, 0 high, 1 low, 4 informational. None blocks.
5. For the owner: an `IllegalStateException` from a resend is possible and prints "Provisioning failed at step unknown. Everything was undone." (finding 1). The exit code is 1 and nothing leaks. Fix it before or in Task 29, not as a blocker. Judgment call: a resend on a Suspended Workspace queues a job that the worker won't run (finding 4). Proposed status: `resend-invitation` → `passing`. I did not change it; the card did not ask me to.

## Summary
`WorkspaceProvisioningService.resendFirstAdminInvitation` checks three things in order: the site exists, the recorded
`first_admin_account_id` exists, and `hasSignedIn` (asked inside `TenantContext.runIn`) is false. Only then does it
call `InvitationJobQueue.queueFirstAdminInvitation` once. A queue failure is logged (site name, id and exception class)
and rethrown. `OpsRunner` adds `resend-invitation --site`. It exits 0 with "Invitation queued." and exits 1 with the
refusal's rule. The new `RegistryRepository.findFirstAdminAccountId` is a parameterised read, the one approved read
method. Tests cover every acceptance criterion and edge row of the task, and each test asserts what it names.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table below: all 7 criteria PASS. |
| Completeness | pass | No MISSING; no EXTRA behaviour. The usage line and the forbidden-command test now include `resend-invitation`. |
| Correctness | pass | 8 unit + 49 IT, 0 failures; spotless passes; no CRITICAL finding. |
| Integration | pass | `WorkspaceProvisioning.resendFirstAdminInvitation(String)` matches the Interface Contracts. `FirstAdminCreator.hasSignedIn` was already on main (identity `AccountFirstAdminCreator`). `JobRunrInvitationJobQueue` is unchanged. `workspace.sh` passes `"$@"`, so the new command works through the script. |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-013.10 no delete, rename or read command | PASS | `OpsRunnerIT.offersNoCommandThat…_AC_013_10_AC_013_1`: new rows for `resend-invitation` with no `--site`, with `--admin-email` and with `--site` twice; the method-name check still holds |
| 2 | AC-013.13 one service with `resendFirstAdminInvitation`; the script has no logic | PASS | `WorkspaceProvisioning.java:20`; `OpsRunner.java:101-107` only forwards `--site`; rules enforced in the service |
| 3 | AC-013.17 one job, ids only | PASS | `OpsRunnerIT.resendInvitationExitsZero…`: `jobasjson` holds the Account id, not the email; `ResendInvitationIT.queuesOneMoreInvitationWithTheTwoIds_AC_013_27` |
| 4 | AC-013.18 queue failure keeps everything, logged without email | PASS | `WorkspaceProvisioningService.java:208-213`; `ResendInvitationIT.aQueueFailureReachesTheCaller…_AC_013_18_edge_62` (registry snapshot unchanged, no email in output, the retry succeeds) |
| 5 | AC-013.27 queue one more job, change nothing else | PASS | `ResendInvitationIT` snapshots `tenant_workspace` and `workspace_email` and checks no events, no `createFirstAdmin` and no sign-in provisioner call; `OpsRunnerIT` compares the full registry row before and after |
| 6 | AC-013.28 MSG140 when signed in; refusal on `siteName` for an unknown site or no Admin id | PASS | `WorkspaceProvisioningService.java:198-207`; `ResendInvitationIT.refusesWithMsg140…`, `refusesOnSiteName…` (unknown, no Admin, null, blank); `OpsRunnerIT.resendRefusals…` (exit 1, message, no job) |
| 7 | AC-013.29 `hasSignedIn` inside `runIn`; Suspended does not change the answer | PASS | `WorkspaceProvisioningService.java:205`; `ResendInvitationIT.asksHasSignedInInsideRunInAlsoWhenSuspended_AC_013_29` records the binding during the call and checks it is released |
| — | Edge 62 / 95 / 96 | PASS | 62: no email in the output, logs or `jobasjson`. 95: `anAdminWhoSignsInBetweenTwoResends…`. 96: `JobRunrInvitationJobQueueTest.twoCallsForTheSamePair…` plus two real `ENQUEUED` rows in `OpsRunnerIT` |

### Card question: can `OpsRunner` print "Provisioning failed at step unknown." for a resend?
Yes. `OpsRunner.java:112-118` catches every `IllegalStateException`, and a resend can throw one:
- `AccountFirstAdminCreator.java:72` throws `IllegalStateException("no such Account in the Workspace")` when the recorded
  `first_admin_account_id` has no Account in the Workspace database. That happens after a tenant restore from an older
  backup, or when someone removes the row by hand.
- `PasswordCipher.java:73` throws `IllegalStateException` when the tenant pool opened for `hasSignedIn` cannot decrypt
  the stored password (a wrong `CATALOG_SECRET_KEY`).
- A Jobs database outage arrives as a Hikari or JobRunr exception, not an `IllegalStateException`, so it prints "The
  command failed: <class>".

Effect: exit 1 (correct), nothing changed, and no email or exception message printed, so no acceptance criterion is
broken. AC-013.6's "name the failing step" applies to `create`. The text is still wrong for a resend: it says
"Provisioning", "step unknown" and "Everything was undone." Task 29 would also record `FAILED: unknown`. A fix is
needed, but it does not block this task (finding 1).

## Traceability
```
✓ AC-013.10  OpsRunnerIT
✓ AC-013.13  ops-script-static.test.sh, WorkspaceRulesTest, WorkspaceProvisioningIT, WorkspaceProvisioningRulesIT, OpsRunnerIT
✓ AC-013.17  FirstAdminInvitationJobHandlerTest, JobRunrInvitationJobQueueTest, InvitationEmailIT, InvitationJobQueueIT, ResendInvitationIT, WorkspaceProvisioningIT, OpsRunnerIT
✓ AC-013.18  FirstAdminInvitationJobHandlerTest, JobRunrInvitationJobQueueTest, InvitationEmailIT, InvitationJobQueueIT, ResendInvitationIT, WorkspaceProvisioningIT
✓ AC-013.27  JobRunrInvitationJobQueueTest, ResendInvitationIT, OpsRunnerIT
✓ AC-013.28  ResendInvitationIT, OpsRunnerIT
✓ AC-013.29  ResendInvitationIT
✗ AC-013.30  no test (Task 29)
✗ AC-013.31  no test (Task 29)
trace platform (STORY-013): 29/31 acceptance criteria have a test
```

## Issues

CRITICAL (blocks pass): none.

Informational (does not block), ranked:
1. **[Low]** `backend/src/main/java/vn/tsolve/platform/seed/OpsRunner.java:112-118`: a resend that throws
   `IllegalStateException` prints "Provisioning failed at step unknown. Everything was undone." (see the card question
   above).
   Fix: apply the step parsing only when the command is `create`. For other commands, print the generic "The command
   failed: <class>" line. Add an `OpsRunnerIT` row where `hasSignedIn` throws `IllegalStateException`. Do it before
   Task 29 maps the result to `FAILED: <step>`.
2. **[Info]** `infra/ops/workspace.sh:5-7`, `infra/README.md:18` and `:697-703`: the usage header and the runbook still list
   only `create`, `suspend` and `reactivate`, but the Task 28 walkthrough uses `workspace.sh resend-invitation`.
   Fix: add the line, and add `resend-invitation` to the loop in `infra/tests/ops-script-static.test.sh:388`.
3. **[Info]** `OpsRunner.java:101`: `resend-invitation` is the `default` branch. It is correct only because `parse()`
   rejects unknown commands.
   Fix: use `case "resend-invitation" ->`, with a `default` that returns `usage()`.
4. **[Info, judgment call]** On a Suspended Workspace the resend queues a job (as AC-013.27 and .29 allow). The worker
   then refuses that job while the Workspace is Suspended: `TenantExecutionServiceImpl.java:25`, "Job workspace is
   unavailable or suspended". JobRunr retries it and then fails it.
   Fix: none in code. The owner decides whether the service should refuse a resend for a Suspended Workspace, which
   would be a spec change.
5. **[Info]** `WorkspaceProvisioningService.java:205-209`: the Admin can sign in between `hasSignedIn` and the enqueue,
   which sends one harmless extra email. Edge 95 covers only the gap between the Console row and the click. No fix
   proposed.

### Assumptions made
- The resend refusal text does not have to print the code `MSG140`. The runner prints the rule ("The first Admin has
  already signed in."), which matches the card's text "already signed in"; the code is on the exception for the
  Console.
- The developer's verify result applies to this tree: `git status` shows the same 6 modified files and 1 untracked
  file, and nothing is committed on the branch. There is no Task 28 session log in `05-implementation/platform/`
  to compare timestamps against.

### Security review (personal data, ops command)
| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 0 |

- Secrets: the diff adds none (the test key `KEY` already existed).
- Dependencies: `pom.xml` is unchanged, so no audit was run.
- Tampering: the new SQL is parameterised.
- Information disclosure: the output, the logs and `jobasjson` were checked for the email by tests (edge 62). The
  refusal texts are fixed and do not repeat the site name.
- Elevation of privilege: there is no new HTTP surface; the `ops` profile runs only on the VPS or a developer machine,
  and the Console endpoint is `platform-console`'s.
- Repudiation: the ops commands are not in the Operator Audit yet. That is Task 29 (AC-013.30) and out of scope.

## Test Report
`mvn verify "-Dtest=JobRunrInvitationJobQueueTest" "-Dit.test=ResendInvitationIT,OpsRunnerIT" "-Dsurefire.failIfNoSpecifiedTests=false"`:
JobRunrInvitationJobQueueTest 8/0 failures; ResendInvitationIT 13/0; OpsRunnerIT 36/0 (IT total 49/0, 0 skipped).
`spotless:check` ran, BUILD SUCCESS, 42.6 s. The full suite was not re-run; the developer's full verify on this tree
reported 5124 unit + 69 IT, 0 failures. Details: `task-28-resend-invitation-test-report.md`.
