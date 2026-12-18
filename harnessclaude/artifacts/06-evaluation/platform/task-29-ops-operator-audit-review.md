---
module: platform
feature: ops-operator-audit
task: 29
verdict: pass
attempt: 1
date: 2026-12-17
reviewer: tsolve-code-reviewer (Opus)
iteration: 2
---

1. Verdict: pass, attempt 1. The uncommitted Task 29 diff in `T-Solve-wt-KAN-522` meets AC-013.30 and AC-013.31 (and keeps AC-013.15 / .27). It also covers edge rows 62, 97 and 98. Every command that reaches `WorkspaceProvisioning` with a site writes one entry with `ops-script:<user>`. A failed write keeps the command's result, prints that the action is not in the Operator Audit and exits 1. The `ops` profile refuses to start without `OperatorAuditTrail`.
2. Files: this review and `task-29-ops-operator-audit-test-report.md`, both in `harnessclaude/artifacts/06-evaluation/platform/`.
3. Checks: the targeted `mvn verify` gave 27 unit + 43 IT tests, 0 failures, with `spotless:check`, BUILD SUCCESS. It took 54.2 s (57 s wall clock). `trace` (under 1 s) reports "31/31 acceptance criteria have a test". There is no PR yet, so there is no CI result.
4. Findings: 0 critical, 0 high, 1 medium, 3 low, 3 informational. None blocks.
5. For the next card: add the three small tests of findings 1–3 to `OpsAuditRecorderTest` before the commit; finding 1 matters most because `operator_audit_entry` is append-only, so a leaked email cannot be removed. Add one sentence to `infra/README.md` §15 (finding 4). Judgment calls: runs with no site record nothing, and a non-create failure records `FAILED: <command>`. Both follow the card, see Assumptions. The `deploy` user is shared (finding 6). Proposed status: `ops-operator-audit` → `passing`. I did not change it; the card did not ask me to.

## Summary
`OpsRunner` now reads `TSOLVE_OPS_ACTOR` after the usage check and refuses a missing or blank one before any service
call (exit 1). It runs the command and builds the result: `DONE`, `REFUSED: <rule>`, `FAILED: step <n|unknown>` for
`create`, or `FAILED: <command>` for the others. It then hands that result to the package-private `OpsAuditRecorder`. The
recorder skips a null or blank site. It trims and lower-cases the site, replaces any value with `@` by
`(not a site name)` and cuts it to the column's 63 characters. It drops everything from `@` in the OS user and calls
`OperatorAuditTrail.record`. A failing record logs only the exception type and turns the exit code into 1.
`ProvisioningPortsCheck` gains the `OperatorAuditTrail` bean for the `ops` profile only. `workspace.sh` passes
`-e TSOLVE_OPS_ACTOR="$(id -un)"`. The rules that reach the result are fixed text (`WorkspaceRules`,
`WorkspaceProvisioningService.refusal`), and none of them holds the refused value. The Console's
`CatalogOperatorAuditTrail` is on main and is wired in the `ops` profile. `OpsStartupIT` proves this end to end
with a real `operator_audit_entry` row.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 below: all rows PASS. |
| Completeness | pass | No MISSING. There is no EXTRA behaviour. The `@` and 63-character guards serve AC-013.30's "no email" clause and the column size. |
| Correctness | pass | 27 unit + 43 IT, 0 failures, spotless pass. No CRITICAL finding. Three guards/decisions have no test (findings 1–3). |
| Integration | pass | Uses the contract `record(actor, action, siteName, result)` as declared. It meets `CatalogOperatorAuditTrail`'s non-blank checks and the column sizes (actor 320, action 40, site 63, result 200). `WorkspaceProvisioningService` has no `OperatorAuditTrail` (test). |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-013.30 one entry per command, actor `ops-script:<OS user>`, command, site, result (done / refused with rule / failed with step), time | PASS | `OpsRunner.java:85-137`, `OpsAuditRecorder.java:21-30`; `OpsAuditRecorderTest.recordsOneEntryPerCommandWithItsResult_AC_013_30` (8 shapes); `OpsStartupIT` (real row, `at` set) |
| 2 | AC-013.30 no email address in clear | PASS (partly tested) | refused `create` with a taken email: `refusedCreateRecordsTheRuleAndNoEmail_AC_013_30_edge_62`; site/actor `@` guard `OpsAuditRecorder.java:27,29` untested (finding 1) |
| 3 | AC-013.30 `WorkspaceProvisioning` records none | PASS | `workspaceProvisioningRecordsNoOperatorAuditEntry_AC_013_30` |
| 4 | AC-013.31 failed record keeps the result, says so, exits non-zero | PASS | `OpsAuditRecorder.java:31-36`, `OpsRunner.java:137`; `aFailedRecordKeepsTheResultSaysSoAndExitsNonZero_AC_013_31_edge_97` (done create and refused suspend) |
| 5 | AC-013.31 `ops` refuses to start without `OperatorAuditTrail` and names it | PASS | `ProvisioningPortsCheck.java:34-37`; `opsRefusesToStartWithoutOperatorAuditTrailAndNamesIt_AC_013_31`, non-ops starts without it |
| 6 | Edge 98 missing/blank actor refused before the command, nothing recorded | PASS | `OpsRunner.java:85-89`; `refusesWithoutAnActorBeforeTheCommand_edge_98` (null, "", blanks) |
| 7 | AC-013.15 / AC-013.27 unchanged | PASS | `ProvisioningPortsCheckTest` edge 64 cases, `OpsRunnerIT` 37 green |

## Traceability
```
✓ AC-013.15  JobRunrInvitationJobQueueTest, ProvisioningPortsCheckTest
✓ AC-013.27  JobRunrInvitationJobQueueTest, ResendInvitationIT, OpsRunnerIT
✓ AC-013.30  OpsAuditRecorderTest, OpsStartupIT
✓ AC-013.31  OpsAuditRecorderTest, ProvisioningPortsCheckTest
! ids in tests but not in the spec: AC-003.8, AC-005.11 (pre-existing)
trace platform (STORY-013): 31/31 acceptance criteria have a test
```

## Issues

CRITICAL (blocks pass): none.

1. **[Medium][test gap]** `backend/src/main/java/vn/tsolve/platform/seed/OpsAuditRecorder.java:27,29`. No test covers the `@`
   guard on the site and on the OS user. These are the only things that keep an email typed into `--site` (or a
   `user@domain` login) out of the entry. `operator_audit_entry` is append-only (a trigger refuses UPDATE/DELETE), so
   a regression would leave an email there that cannot be removed. **Needs a test: yes, before the commit.**
   Fix: in `OpsAuditRecorderTest`, `suspend --site Owner@x.test` should record `(not a site name)`, and the actor `hieu@corp.test`
   should record `ops-script:hieu`. Assert `EMAIL_PATTERN` is absent from every field.
2. **[Low][test gap]** `OpsAuditRecorder.java:27`. No test covers the 63-character cut. Without the cut, a long site would
   overflow `site_name VARCHAR(63)`, and a completed command would report "not in the Operator Audit" with exit 1.
   A side effect: the cut prefix of a refused 64+ character site can equal an existing Workspace's 63-character name.
   The catalog then attaches the entry to that Workspace (`target_id`). **Needs a test: yes (cheap).** Fix: add a test
   with a 70-character site. Optionally record `(not a site name)` for any site over 63 characters, as for `@`,
   because such a site can never be valid.
3. **[Low][test gap]** `OpsRunner.java:78-84` and `OpsAuditRecorder.java:22-24`. The card's decision is not pinned by
   a test: a usage error (exit 2) and a `create` refused for a missing site record nothing and print no audit message.
   `OpsRunnerIT` holds a mock trail but never verifies it. **Needs a test: yes, recommended.** This is where the code
   narrows AC-013.30's literal "each command ends". Fix: `suspend` with no `--site` should exit 2 with an empty trail.
   `create` with no `--site` and a mocked refusal should exit 1 with an empty trail, and no "not in the Operator Audit".
4. **[Low][docs]** `infra/README.md:707-722` (§15) does not say three things: each command is recorded in the
   Operator Audit, exit 1 can also mean "done but not recorded" (read the message), and the `ops` profile needs
   `TSOLVE_OPS_ACTOR`, which `workspace.sh` sets. **No documented or scripted call breaks.** Every documented call
   goes through `workspace.sh`: README §15 lines 712-715 and 806, and `docs/runbooks/onboard-company.md:68`. Both
   compose files say `ops` runs only through it. No CI job or `infra/tests` script starts the `ops` service directly.
   A hand-run `docker compose run ops …` now exits 1 with a message that names `workspace.sh`. Fix: one sentence in §15.
5. **[Info][maintainability]** `OpsRunner.java:111-115`: `default ->` runs `resendFirstAdminInvitation`. A command
   that is added to `OPTIONS` but not to the switch would silently resend an invitation. Fix: use an explicit
   `case "resend-invitation" ->` and `default -> throw new IllegalStateException("unhandled command")`, which is
   recorded as `FAILED: <command>`.
6. **[Info][repudiation]** `infra/ops/workspace.sh:29`: `infra/README.md:506` says the VPS runs docker as the shared
   `deploy` user, so on staging every entry will read `ops-script:deploy`. That meets "the operating-system user"
   literally, but it does not name a person. Owner's call: personal accounts in the `docker` group, or accept it.
   The actor can also be set to any value by whoever can run docker on the host. The developer noted this; it is Low.
7. **[Info][test gap]** `infra/tests/ops-script-static.test.sh:111-139` checks only the arguments after `ops`. Nothing
   asserts `-e TSOLVE_OPS_ACTOR=<user>`. If that line were lost, every command would be refused, which is visible at
   once. Optional.

## Assumptions made
- Runs without a site record nothing (card decision). This fits the port: `CatalogOperatorAuditTrail` refuses a blank
  `siteName`. AC-013.30 is read as "commands that reach the service with a site". A one-line note in AC-013.30 at the
  next spec change would remove the gap between the spec and the code.
- A failure of `suspend` / `reactivate` / `resend-invitation` records `FAILED: <command>` (card decision). These
  commands have no numbered steps, so "failed, with the step" cannot apply to them literally.
- A missing actor exits 1 (not 2): a configuration error, not a usage error. The spec does not settle this.

## Security Review — platform (Task 29) — 2026-12-17

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 1 | 0 |
| STRIDE | 0 | 0 | 0 | 1 |

- Secrets: the diff adds no key, password or env file. Dependencies: none added (no audit needed).
- Code: finding 1 (an untested guard keeps PII out of an append-only table). The recorder logs only the exception's
  simple name. The result holds fixed-text rules or a step number, never the refused value.
- STRIDE: Spoofing/Repudiation is Low (finding 6). Tampering: the entry is written through a parameterised repository in its
  own transaction, and the table is append-only. Information disclosure: covered by the guards and edge 62. DoS and
  elevation of privilege are not affected: the CLI is reachable only by a host user with docker access.

## Test Report
Targeted `mvn -B verify -Dtest=OpsAuditRecorderTest,ProvisioningPortsCheckTest,AccountFirstAdminCreatorOpsProfileTest
-Dit.test=OpsRunnerIT,OpsStartupIT,OperatorAuditIT` (plus `failIfNoSpecifiedTests=false`): unit "Tests run: 27,
Failures: 0", IT "Tests run: 43, Failures: 0", `spotless:check` pass, "BUILD SUCCESS", 54.2 s. `sdd.ts trace platform
STORY-013`: "31/31 acceptance criteria have a test". The full suite was not run (the developer's verify on this tree:
5141 unit + 43 IT, 0 failed; the full suites run in CI on the PR). Details: `task-29-ops-operator-audit-test-report.md`.
