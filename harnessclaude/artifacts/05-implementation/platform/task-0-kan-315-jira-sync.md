# KAN-315 Jira sync, 2026-12-22

Checked the 40 features that were not passing against the supplied Jira list. Review files are under `06-evaluation/<module>/`. Profile files are under `frontend/src/features/my-profile/`.

## Identity

| Feature | Before | After | Jira | Evidence file or reason |
|---|---|---|---|---|
| operator-sign-in | pending | passing | KAN-233 Done | `task-29a-operator-sign-in-review.md` passed. The email fix landed in a47c956e and the separate 29b session passed and merged in 9736652a. |
| platform-adapters | pending | pending | KAN-247 Done | Task 14b still uses `AcceptAllWorkspaceEmailRegistry.java`. The 14a review covers only first Admin creation. |
| profile-account | pending | evaluating | KAN-236 Done | `pages/MyProfilePage.tsx` and `pages/MyProfilePage.test.tsx` |
| profile-viewable-spaces | pending | evaluating | KAN-237 Done | `components/SpacesSection.tsx` and `pages/MyProfilePage.test.tsx` |
| my-solutions-contract | pending | evaluating | KAN-238 Done | `mocks/handlers.ts` and `mocks/handlers.test.ts` |
| my-solutions-table | pending | evaluating | KAN-238 Done | `components/MySolutionsSection.tsx` and `MySolutionsSection.test.tsx` |
| my-solutions-counters | pending | evaluating | KAN-238 Done | `components/StatusCounters.tsx` and `StatusCounters.test.tsx` |
| my-solutions-filters | pending | evaluating | KAN-238 Done | `components/SolutionFilters.tsx` and `SolutionFilters.test.tsx` |
| keycloak-sign-in | pending | pending | Jira not checked | Old Task 23 was split. |
| account-sub-binding | pending | evaluating | KAN-296 Done | `identity/account/AccountSignInService.java` and `AccountSubBindingTest.java` |
| my-solutions-summary-backend | pending | pending | KAN-335 Jira not checked | No summary endpoint in `MyProfileController.java` or corresponding backend test. |
| jira-account-link-lookup | evaluating | evaluating | KAN-358 Jira not checked | No matching pass review. |
| jira-linked-account-ids | evaluating | evaluating | KAN-367 Jira not checked | No matching pass review. |
| my-solutions-hidden | evaluating | evaluating | KAN-489 Jira not checked | No matching pass review. |
| one-jira-link-per-account | in-progress | in-progress | KAN-490 Jira not checked | Merged in 29cbdd9a. No matching pass review or confirmed Done status. |
| first-admin-creator | evaluating | passing | KAN-247 Done | `task-14a-first-admin-creator-review.md` passed on attempt 2 with zero open findings. Merged in 61f37325. |

## Platform

| Feature | Before | After | Jira | Evidence file or reason |
|---|---|---|---|---|
| tenant-context | pending | pending | KAN-99 Jira not checked | Old Task 1. |
| tenant-schema | pending | pending | KAN-98 Jira not checked | Old Task 2. |
| row-level-security | pending | pending | KAN-100 Jira not checked | Old Task 3. |
| workspace-registry | pending | pending | KAN-98 Jira not checked | Old Task 4. |
| local-compose | pending | in-progress | KAN-259 | Merged in #661. `infra/tests/local-stack.test.sh` has not been run and nobody has started the stack from the README, so the task is not done. |
| ci-images | pending | pending | KAN-250 To Do | Jira still To Do. |
| staging-servers | pending | pending | KAN-261 To Do | Jira still To Do. |
| edge-caddy | pending | pending | KAN-262 In Progress | Open PR. |
| staging-cd | in-progress | in-progress | KAN-263 In Progress | KAN-14 reviews do not close Task 15. |
| demo-seed-workspaces | pending | pending | KAN-260 To Do | Open PR. |
| local-data-plane | pending | passing | KAN-249 Done | `task-1-local-data-plane-review.md` failed. Fixes verified below. `task-1-local-data-plane-pr2-review.md` passed and PR 2 merged in 162c498e. |
| signed-url-route | pending | pending | KAN-265 To Do | Jira still To Do. |
| jira-site-link | evaluating | evaluating | KAN-266 Done | No matching pass review. |
| forge-token | pending | pending | KAN-267 To Do | Jira still To Do. |
| jira-tenant-resolver | pending | in-progress | KAN-269 | Moved by #663, which covers AC-006.4 and AC-006.5. The other criteria of Task 21 are open. |
| ai-vps | pending | pending | KAN-270 To Do | Jira still To Do. |
| demo-seed-contributors | pending | pending | KAN-271 To Do | Open PR. |
| backup-restore | pending | pending | KAN-272 To Do | Open PR. |
| monitoring | pending | evaluating | KAN-273 Done | PRs A–C merged. See `infra/monitoring/alerts.yml`, `dashboard.json` and `infra/tests/monitoring-config.test.sh`. Only PR A has a review in `task-25a-monitoring-review.md`. |
| load-test | pending | pending | KAN-274 In Progress | Task 26 calls for `infra/loadtest/tsolve.js`, which is absent. |
| forge-security-chain | pending | pending | KAN-268 To Do | Jira still To Do. |
| tenant-alerts | evaluating | evaluating | KAN-525 Jira not checked | `task-34-tenant-alerts-review.md` passed, but `task-34-tenant-alerts.md` keeps it open pending the stale-sync alert on staging. No later confirmation found. |
| workspace-restore | pending | pending | KAN-526 Jira not checked | Open PR. |
| console-workspace-create | pending | pending | KAN-534 Jira not checked | Open PR. |

Task 1 has two PRs. The PR 1 Git log (fd538a7e) records the fixes. `10-tsolve-dbs.sh` grants `pg_read_all_stats`. `DataPlaneRolesIT.java` checks membership, `template1` and `SUPERUSER`. `compose.staging.yml` uses inline blanks and `data-plane.test.sh` checks the rendered Compose model and the grant. `.env.example` lists `KEYCLOAK_DB_NAME` and `KEYCLOAK_DB_USER`.

Both audits found only the existing `jira-app` approval failure. Warnings rose from 288 to 289 because `audit.ts` matches the failed PR 1 filename but skips the passing `-pr2-review.md` suffix.

## Old names

These five names have no current feature line. The earlier plans are in a096419a (identity) and 8bbd37f4 (platform).

- `keycloak-sign-in` split into `keycloak-prerequisites`, `keycloak-realm`, `keycloak-sign-in-start` and `keycloak-callback` (KAN-287, 276, 288 and 289, all Done).
- `tenant-context` became `one-tenant-holder`, `no-workspace-fallbacks`, `background-work-bound` and `tenant-routing`.
- `tenant-schema` split across `local-data-plane`, `registry-db` and `row-guard`. A database per Workspace replaced the shared base entity.
- `row-level-security` became `row-guard` and the Workspace setting in `tenant-routing`.
- `workspace-registry` split into `registry-db`, `registry-staging-script`, `workspace-catalog`, `registry-adopt-bluefin`, `catalog-lookups` and `catalog-worker-tenant`. Creation and Jira linking moved to `provisioning-core`, `provisioning-rules` and `jira-site-link`.

## KAN numbers added to 78 headings

Each pair gives the task and its Jira number. All missing headings had evidence in the plan or Git history.

- Identity iteration 1 — 37 → KAN-358 (1cb35ed3), 40 → KAN-367 (68f62daa), 42 → KAN-490 (29cbdd9a), 43–56a including 49a → KAN-539 (08477be9).
- Identity iteration 2 — 61–64 → KAN-552 (28b6455c, 8bcbb7e0, 1b1098e9, bd43759b).
- Platform iteration 1 — 1–2 → KAN-249–250, 3a → KAN-251, 3b → KAN-386 (cba30b5f), 4 and all four parts → KAN-252 (ccb1f8b7), 5 → KAN-253, 6a-1/6a-2 → KAN-384/385, 6-1 → KAN-461, 6-2 → KAN-254, 7a–7d → KAN-255, 8a–8b → KAN-256, 9/9a/9b → KAN-257, 10/10a → KAN-258, 10b → KAN-460, 11a → KAN-475, 11–22 → KAN-259–270, 23–24 → KAN-186.
- Platform iteration 2 — 23–26 → KAN-271–274, 27–29 → KAN-520–522, 30 → KAN-519, 31–32 → KAN-523, 33–35 → KAN-524–526, 36 → KAN-534 (b990c283).
