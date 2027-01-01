---
module: platform-console
feature: creation-log-link
task: 29
verdict: pass
attempt: 1
date: 2027-01-01
reviewer: Claude Code (tsolve-code-reviewer, for Hiếu)
iteration: 1
---

# Review: platform-console — Task 29 and platform Task 42: "Open logs" links and the creation log view (KAN-727)

Scope: `fbd4ae19e..7dfacc362`, what PR #950 adds on top of PR #946. The features are `creation-log-link` (29) and platform
`creation-log-view` (42).

## Summary
The links, the retention text and the Grafana view do what the three criteria ask. CI is green on the reviewed commit.
One Low finding, which does not block. The staging checks of the design are still open.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | See the table below |
| Completeness | pass | Every criterion in scope has code and a test that checks it; nothing extra |
| Correctness | pass | All 17 CI checks pass on `7dfacc362` |
| Integration | pass | Contract, generated client and backend agree; the setting reaches the `console` service; the merge commit has no conflict edits |

## Spec compliance

| Criterion | Status | Evidence |
|---|---|---|
| Console AC-013.11 | PASS | `SignupReviewServiceImpl.java:115-131` builds the attempt and step links. `SignupProgressDrawer.tsx:22-30` opens them in a new tab. `attemptAndStepCarryTheLogUrl_AC_013_11` checks exact addresses, `unfinishedStepLogsRunToNow_edge_1` a step without an end |
| Console AC-013.12 | PASS | No link without a Grafana address (`noUrlWithoutGrafana_AC_013_12`) or for an old attempt (`noUrlForAnOldAttempt_AC_013_12`, both sides of the limit). The sentence uses the configured number (frontend test with 30 days) |
| Platform AC-013.37 | PASS | `provisioning-log.json` filters `{service="console"}` by `ref=<id>`. The live check in CI signs in as a Viewer, reads the dashboard and gets only the Console line of that id |

## Checks beyond the criteria
- **Log lines match the filter:** `ProvisioningReporter` and `AttemptRecorder` write `ref=<id> ` with the trailing space the
  query needs. Approvals run in the `console` service, the label of the query.
- **Deploy:** `infra/scripts/deploy.sh` recreates the monitoring services when `infra/monitoring` or
  `infra/compose.monitoring.yml` changes, so the new mount should appear. Read, not run.
- **Images:** the live check uses the Grafana and Loki versions of `compose.monitoring.yml`.

## Traceability
- `sdd.ts trace platform-console STORY-013`: 13/13.
- `sdd.ts trace platform STORY-013`: 37/37.

## Issues

### Critical, Medium
None.

### Low (does not block)
1. **`.env.example:330` — nothing says that `CONSOLE_LOG_RETENTION_DAYS` must match Loki.** Loki's 15 days are set apart in
   `infra/monitoring/loki.yml:31` (`retention_period: 360h`). With the setting at 30, the Console says "Log lines are kept
   30 days." and links to empty log views for attempts of 15 to 30 days. Found by reading, not run.
   Fix: one comment line that names `retention_period` in `infra/monitoring/loki.yml`, and the same note beside
   `retention_period`.

## Security Review — platform-console and platform — 2027-01-01

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | not run: no dependency changed | | | |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 0 |

- **Access:** the progress endpoint keeps its Operator check (`SignupReviewController.java:61`).
- **Link injection:** a link is the configured Grafana origin, a fixed path, a UUID and numbers. No user text enters it.
- **Disclosure:** the lines that carry `ref=` hold the step name, outcome, duration and class name only. Links use
  `rel="noreferrer"`.
- **Secrets:** the only passwords in the diff are throwaway ones of the test containers, on a network with no published
  port. `gitleaks` passes.

## Still to confirm on staging (design, "To confirm on staging")
1. An Operator who is not a Grafana administrator opens a link and sees the lines. CI puts the id into the query itself, so
   Grafana filling `ref` from the address has not been seen in a browser.
2. The lines behind one real success and one forced failure hold no secret or personal data.
3. CD recreates `grafana` and the dashboard appears.

## Assumptions made
None beyond the decisions on the card.

## Proposed status
`evaluating` for both features now, `passing` when the three staging checks are done: the design asks for them "before the
feature is called done". The card does not ask for a status change, so none was made. Both read `pending`.

## Test Report
See `task-29-creation-log-link-test-report.md`.
