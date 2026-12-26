---
module: identity
date: 2026-10-25
owner: BA
---

# Spec: identity

> **Platform asks (06/12, KAN-518 / KAN-528):** criteria AC-001.80, AC-001.81, AC-001.82, AC-010.9, AC-010.10, AC-013.23 and AC-013.24 were added by the platform owner. Plan and implement them; do not drop or reword them without Hiếu's OK.

UC-01…03 (owner Trần Trung Hiếu, Jira KAN-103, KAN-104, KAN-106, KAN-160) retain STORY-001…003.
UC-04…07 (KAN-107…110, owner Phạm Tùng Dương) are the frontend/MSW delivery in STORY-004…007. STORY-008 specifies the included Project handover of KAN-111 (Jira UC-08). STORY-009 specifies the included Space handover of KAN-112 (Jira UC-09); neither adds a standalone screen.

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2026-12-27 | new STORY-017; STORY-012, STORY-014 | **Project members chosen in T-Solve while no Jira role is mapped (KAN-675).** New STORY-017 (AC-017.1 to AC-017.6): the port `ProjectMembers` for project-integration STORY-023. New AC-012.12: a warning before the first role mapping replaces these members. AC-014.2 reworded: the label of the Roles Project Manager and Resolver names their source. Decisions ID2 and ID12 follow, ID20 added | Jira's Free plan refuses to change the role members of a team-managed project, so no Project could get its people. User decisions 27/12: one source at a time; both roles |
| 2026-12-26 | STORY-016 | New AC-016.7: a pending hand-over ends without an event or a notification when the previous Project Manager is a Project Manager of the Project again. AC-016.3 follows | BUG-667 (KAN-652): after a role mapping was changed and changed back, a Project Manager was told that the Project was handed over from them to themselves. User decision 26/12 (Trần Hải Anh) |
| 2026-12-26 | STORY-012 | New AC-012.11: a Jira role that belongs to one team-managed project carries that project's key in the mapping options, and the web app shows it after the role name. AC-012.2 and Interface Contracts follow | BUG-665 (KAN-665): six roles Administrator and six roles Member could not be told apart on the tab Jira mapping. User decision 26/12 (Trần Hải Anh), layout A of three |
| 2026-12-25 | STORY-001 | **A Deactivated account no longer sticks either (KAN-433).** MSG10 also goes through the Keycloak end-session URL and comes back as `/login?state=MSG10`: AC-001.13, AC-001.42 and AC-001.84 reworded; Interface Contracts follow. No criterion added or removed | System test on staging, 25/12 (Phạm Tùng Dương): after MSG10 the next sign-in reused the refused account and never showed the Google account chooser; the change of 22/12 covered MSG09 only |
| 2026-12-25 | STORY-001, STORY-013 | New AC-001.85 and AC-001.86 (`WorkspaceAccountReader`: latest sign-in and number of Accounts signed in since a moment) and AC-013.26 and AC-013.27 (gauge `tsolve_jira_connected`); AC-013.18 and AC-013.23 unchanged | KAN-614 (Platform Console: Jira not connected, sign-ins per company; BUG-595). Hiếu's answers Q1 = A and the defaults, 25/12 |
| 2026-12-24 | STORY-002, STORY-003 | AC-002.7: Log out is in the user menu only, no longer also on My Profile. AC-003.1: one row for the Departments | UI review of 24/12: two Log out buttons on one screen, and "Department" and "Departments" with the same value. User decision 24/12 |
| 2026-12-23 | STORY-003 | **My Solutions leaves My Profile.** Retired AC-003.6, .8, .9, .11 to .13 and .17 to .24 with `GET /api/v1/me/solutions`, `GET /api/v1/me/solutions/summary` and the written-ticket lookup; AC-003.7, .10 and .14 name the Spaces only; new AC-003.25: a link "My Solutions" to `/solutions?mine=true` | The Solutions screen with Mine and all eight statuses already answers "what happened to my work" (search Purpose 8 and Out of Scope proposed this change); a second list would leave out Drafts and Needs update. User, 23/12: "build it only if it is needed, where it fits the user"; independent UX review the same night |
| 2026-12-23 | STORY-001 | New AC-001.83: `JiraAccountLinkLookup.trackerAccountId(UUID accountId)` answers the ticket tracker account an Account is linked to, for the tracker's port `ResolverJiraAccounts`; Interface Contracts follow | tracker iteration-2 OD4, option (a) (user decision 09/12): without it a hand-over never assigned the default or recommended Resolver in Jira. User, 23/12: spec change approved |
| 2026-12-23 | STORY-005, STORY-013 | **The `workspace_email` adapter and backfill (KAN-247, Task 14b).** AC-005.16: a claim is never released, so a failed save keeps the email reserved for that Workspace; `release` leaves the port; the interim accept-all note is removed. AC-013.5: the same for the Jira sync. New AC-005.18 to AC-005.20: the backfill at every start of the web process | User (Hiếu), 23/12 |
| 2026-12-22 | STORY-001 | **A refused account no longer sticks (KAN-433, BUG-248).** New AC-001.84: MSG09 goes through the Keycloak end-session URL and comes back as `/login?state=MSG09`. AC-001.12, AC-001.42 and AC-001.56 reworded to match. `/login` is already an allowed logout address, so no Keycloak setting changes | Keycloak kept the refused account signed in, so the next sign-in reused it; Hải Anh, 22/12 |
| 2026-12-15 | STORY-010 | New AC-010.11: `AccountEmailLookup.emailOf(workspaceId, accountId)` returns an Account's email for platform's invitation job; Interface Contracts follow | KAN-256 Task 8b: the job carries only ids (platform AC-013.17), so the handler needs the email; Hiếu, 15/12 (Q5 = B) |
| 2026-12-14 | STORY-015 | New AC-015.11: `DepartmentNames.names(Set<UUID>)` answers the names of Departments of any status, Deleted included, for knowledge-gap's `GapDepartmentNames` (OD5-A); Interface Contracts follow | Identity iteration-2 plan (#558) NEEDS CLARIFICATION for Task 64; user decision 14/12 (Phạm Tùng Dương): answer A |
| 2026-12-08 | STORY-015 | New AC-015.8 (`KnowledgeGapAssignees` for knowledge-gap), AC-015.9 (`JiraSync.requestRun()`, the "Sync now" of AC-013.2 as a Java call) and AC-015.10 (event `JiraSyncFinished` after a succeeded run) for project-integration; Interface Contracts follow. Decision ID1 confirmed: project-integration builds `ProjectResolvers` from `ProjectRoles` | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` B6, B8; fix F-B): project-integration and knowledge-gap called ports identity did not offer. User, 08/12: fix them all |
| 2026-12-08 | STORY-016 | AC-016.4: a notification storage failure that notification AC-001.6 logs without throwing ends the hand-over; its notification is lost, which is accepted | Review of PR #442; user decision 08/12 (Duong) |
| 2026-12-08 | STORY-013 | Final review of PR #434: AC-013.25 also leaves unchanged the Account of a user whose link write fails, so the run no longer drops its Project memberships and the Project Manager and Resolver Roles derived from them | Independent review of PR #434; user decision 08/12 (Duong) |
| 2026-12-08 | STORY-013 | Code review of PR #434: AC-013.15 closes the open Space hand-overs of a reactivated Account; AC-013.25 leaves the Account of a conflicting user untouched for the run (no lock, memberships and Department kept) and reports a failed link write as `IDENTITY_CONFLICT` | Independent code review of PR #434; lead decision 08/12 under the user's delegation |
| 2026-12-08 | STORY-001, STORY-013 | Review of PR #425: AC-001.79 gives way to AC-013.25 in its conflict cases (skip, keep every link); AC-013.25 skips each user sharing an email; AC-013.19 names the skip reasons and the values before the first run. No behaviour changes from the 07/12 decision; wording only | Independent review of PR #425; lead decision 08/12 under the user's delegation |
| 2026-12-07 | STORY-013 | Add AC-013.25 and the `IDENTITY_CONFLICT` skip reason so the run skips every conflicting Jira user and preserves existing links | user decision 07/12 (Duong) |
| 2026-12-06 | STORY-001, STORY-010, STORY-013 | **Platform asks of WP-11 (KAN-518 / KAN-528, identity KAN-529).** Add AC-010.9 (`FirstAdminCreator.hasSignedIn(workspaceId, accountId)`) and AC-010.10 (it throws without a matching binding or for a missing Account), AC-001.80 (the `grafana` client of the realm `tsolve-ops`), AC-001.81 and AC-001.82 (gauge `tsolve_active_users_24h{workspace}`), AC-013.23 and AC-013.24 (users synchronisation gauges `tsolve_jira_sync_last_success_timestamp_seconds` and `tsolve_jira_sync_last_failure_timestamp_seconds` with `sync="users"`). All tagged (platform WP-11). Interface Contracts, Non-Functional 4 (`TENANT_METRICS_INTERVAL_MINUTES`) and "Required from other modules" follow. No existing criterion reworded | Platform design "Ports owed by other modules" (WP-11), tasks 28, 33, 34; Hiếu, 06/12: step-1 answers Q1 A, Q2 A, Q3 A, Q4 A, Q5 B, Q6 A |
| 2026-12-05 | STORY-005, STORY-006, STORY-007, STORY-013, STORY-014 | **Review of PR #399 (Hiếu, 05/12): Add user kept as a fallback; a Project's only Project Manager cannot be deactivated.** Decision ID12 revised and ID19 added. Un-retired (retired only in this unmerged change): AC-005.1 to AC-005.13 and AC-005.16; STORY-005 is "Add a user account" again. Reworded: AC-005.4, .5, .9, .12 (an Account added by hand has source T_SOLVE and only the Roles Admin and Knowledge Manager; its Department is optional), AC-005.17 (back to the creation audit event), AC-006.2, .5, .6, .14 (a deactivation is refused with 409 `MSG_NEW_IDENTITY_2` while the Account is the only Active Project Manager of an `ACTIVE` Project; the Project Manager is changed in Jira), AC-007.9 (lists those Projects with no recipient), AC-007.10 and .13 (the Department of a T_SOLVE Account stays editable), AC-014.2, .4, .5 (Add user and its take-over by the synchronisation instead of its removal). New catalog message `MSG_NEW_IDENTITY_2` | Review comments of trhieudev1309 on PR #399; user (Dương), 05/12: a hand-added Account is taken over by the synchronisation when its email appears in Jira; the Project Manager check blocks the deactivation and the change is made in Jira |
| 2026-12-05 | new STORY-012..016; STORY-001, 005, 006, 007, 008 | **Issue Assist redesign, WP-09 (KAN-508): Jira user, role and group synchronisation (ADR-0005).** Decisions ID1–ID18. New STORY-012 (the Jira mapping: Jira project role → Project role, Jira group → Department, Project category → Department, AC-012.1–012.10), STORY-013 (the synchronisation every 15 minutes and on "Sync now", matched by email, AC-013.1–013.22), STORY-014 (synchronised fields read-only "From Jira"; Admin assigns only Admin and Knowledge Manager by hand, AC-014.1–014.7), STORY-015 (ports `ProjectRoles`, `ProjectCategoryDepartments` and the Account lookup, AC-015.1–015.7), STORY-016 (a Project Manager change hands over and tells both people through `NotificationService.notify` PROJECT_HANDED_OVER, AC-016.1–016.6). Retired: STORY-005 Add user except AC-005.14 and .15 (AC-005.1–.13, .16; AC-005.17 reworded), STORY-008 Project handover (AC-008.1–.9), the manual Jira link (AC-001.38, .69–.72, .75), AC-007.5 and AC-007.18 (Resolver removal). Reworded: AC-001.16 (the Google name only for an Account not from Jira), AC-001.79 (the synchronisation keeps one link per Account), AC-005.17, AC-006.2, AC-006.5, .6, .14, .15, AC-007.2, .9, .10, .12, .13, .16, .17, .19, .20 (no Project handover and no editing of Project Manager, Resolver or Department; several Project Managers per Project). Requirements, Out of Scope, Interface Contracts and "Proposed shared changes" follow; tasks.md Task 13 (KAN-111) marked retired | Brief `02-discovery/issue-assist-redesign.md` stories 71–75, 77, 78; handoff WP-09; user decisions 05/12 (Q1–Q18, Decisions ID1–ID18) |
| 2026-11-30 | STORY-003 | Add AC-003.24: My Solutions is temporarily hidden on My Profile for every Role and sends no request. AC-003.11 to .14 and .20 to .23 are kept and apply again when it is shown | KAN-489; its backend is not ready for the demo (Hiếu, 30/11) |
| 2026-11-30 | STORY-001 | **Add AC-001.79: one Jira account link per Account.** An Account is linked to at most one ticket tracker account in a Workspace; confirming a link to another one replaces the Account's earlier link (MSG75, no new message), and the database change keeps only each Account's most recent link. AC-001.71 is unchanged (a tracker account still has one link) | User, 30/11: one person should be linked to only one T-Solve account and the reverse; chose "replace the old link" over "refuse with a new message" |
| 2026-11-17 | STORY-005, STORY-006, STORY-007, STORY-009 | **Up to three Knowledge Managers per Space.** A Space may have one to three Knowledge Managers instead of at most one. Reworded AC-005.6, AC-005.13, AC-005.14, AC-007.2 and AC-007.14 (MSG117 now means the Space already has three; its text becomes "`{space_name}` already has the maximum of 3 Knowledge Managers."); AC-006.2, AC-006.5, AC-006.14, AC-007.9, AC-007.16, AC-009.1 and AC-009.2 (a Space needs a handover only when the outgoing Account is its only Active Knowledge Manager; affected Spaces are decided with the Space rows locked); AC-006.15 and AC-007.19 (the outgoing Account's `space_manager` rows are removed). Store: the `space_manager` key becomes (`space_id`, `user_id`), as in the Database Tables baseline. No criterion added or removed. The wiki module's "the Space's Knowledge Manager" (GBR-32) means any Knowledge Manager of the Space | User (Dương), 2026-11-17: several Knowledge Managers per Space; handover only for the last Active one; at most 3; MSG117 text "already has the maximum of 3" |
| 2026-11-17 | STORY-001 | **Add AC-001.77 (jira-app STORY-014).** `JiraAccountLinkLookup` answers the Active Account linked to a ticket tracker account in the bound Workspace, and nothing for no link or an Account that is not Active. No other criterion changed | jira-app STORY-014 (user, 17/11): the Jira App reads the link instead of the `TSOLVE_STUB_JIRA_ASKERS` stand-in |
| 2026-11-13 | STORY-001 | **AC-001.29: the Console rule covers every request (KAN-313, Task 29b review fix).** The 403 `MSG08` answer to an Operator session on `admin.` applies to every request outside the Console list (`POST /api/v1/auth/logout` only, matched exactly by method and path), not only `/api/**`. The rest of the criterion is unchanged | PR #212 review attempt 3; Hiếu, 2026-11-13 |
| 2026-11-12 | STORY-001 | **AC-001.29: an Operator session reaches no Workspace data (KAN-313, Task 29b review fix).** The backend answers 403 `MSG08` to an Operator session on every `/api/**` request on `admin.` outside the Console list, which is `POST /api/v1/auth/logout` only (no CSRF-bootstrap endpoint), whatever the endpoint's own Role check. The rest of the criterion is unchanged | PR #212 review; Hiếu, 2026-11-12 |
| 2026-11-12 | STORY-001 | **AC-001.31 also covers a bad saved request on `admin.` (KAN-313, Task 29b review fix).** A Console callback with a missing, expired or other-site saved authorization request gives `/login?error=MSG06` on `admin.` and creates no session, as every other Console failure does. No other criterion changed | PR #212 review (finding 5); Hiếu, 2026-11-12 (Q-c = yes) |
| 2026-11-12 | STORY-001 | **Harden the realm `tsolve-ops` (KAN-233, Task 29a).** AC-001.66 also requires no username/password form, brute-force detection, and an SSO Session Max of at most 8 hours and Idle of at most 60 minutes (the limits of AC-001.63 and AC-001.64 for `tsolve`). Second factor is TOTP or WebAuthn as before; the design implements it as a required OTP Form step | 29-QA Q2 (A): without these, a local Keycloak user with a password, or a long SSO session, could reach the Console again silently |
| 2026-11-11 | STORY-001 | **Add AC-001.76 (KAN-298, Task 26b step 1 Q4; renumbered from .75 because main added .75 first, KAN-234).** A request with a valid Workspace session has that session's Workspace bound through `TenantScope` for the rest of the request and unbound at its end (also on an exception); requests without a Workspace session get no binding and no default Workspace; a signed-in request that needs the Workspace with none bound answers 500 MSG06 (as AC-004.16 already says for the user list). No other criterion changed | Tenant endpoints (user list, add user, Roles, status, scope checks) throw under a real session because nothing binds the Workspace; user decision A on Q1-Q8 |
| 2026-11-11 | STORY-001 | **Rename the GET field (KAN-234, Task 30a).** AC-001.75: the response field is `jiraSiteName` (the Jira site's name, not the Workspace's) instead of the earlier name; AC-001.69, AC-001.70 and the Interfaces rows say "Jira site name" where they mean the Jira site. Wording only; no behavior changes | Guideline test AC-011.2 (fe-foundation) forbids a Workspace site name field in the API contract |
| 2026-11-11 | STORY-001 | **Jira link: Task 30a QA answers (KAN-234).** AC-001.69: the link request also holds the Jira display name and the Jira site name, the key is `tsolve:jiralink:<SHA-256 hex of the id>`, the URL origin comes from `TSOLVE_SITE_ORIGIN_TEMPLATE`. AC-001.70: the page reads the new GET for X and S (Y from the session), `/jira-link` is its own route outside the guards, "Cancel" goes to `/`, a bad `request` shows MSG141 with no Link button, 401 restarts sign-in, 403 shows MSG06 and offers Link again. AC-001.72: the GET fails the same way, answer order 401 > 403 > 400 (session filter before CSRF filter), the confirm burns the request whatever the outcome. **Add AC-001.75:** `GET /api/v1/auth/jira-link/{requestId}` returns `{ jiraUserName, jiraSiteName }` without consuming. Interfaces rows updated. AC-001.71 unchanged | Task 30a QA, user decisions Q1 to Q10 |
| 2026-11-10 | STORY-001 | **Add AC-001.74 (KAN-297, Task 25b QA Q3).** When the Account step of the callback itself fails (the database is down, `AccountSignInService.signIn` throws, or the verified token has `email_verified` true but no `email`), the callback redirects to `/login?error=MSG06`, expires the sign-in cookie, creates no session and logs one ERROR naming only the Workspace id; it never answers 500. AC-001.14 order unchanged. No other criterion changed | Task 25b QA Q3, user decision A |
| 2026-11-10 | new STORY-011 | **Shared scope checks (KAN-118).** New STORY-011 with AC-011.1 to AC-011.11: the `ScopeAccessService` port (`canAccessDepartment`, `canAccessProject`, `canAccessSpace` and their `require…` forms), the rules per Role (Project Manager: own Department and its Space, Projects as Project Manager; Ticket Resolver: Projects as member, their Departments and Spaces; Knowledge Manager: managed Spaces; Admin and Employee: nothing implicit), deleted Department / Hidden Space / Deactivated Account refused, tenant isolation, 403 MSG08. Interface Contracts `Services` names the port; Out of Scope adds the migration of the per-module ports and Space permissions. No existing criterion changed | User (Dương), 10/11: Q1 port in `identity`, not in `@PreAuthorize`; Q2 the rules per Role as proposed; Q3 only the helpers before the code freeze of 12/11; Q4 403 MSG08 also for an unknown id |
| 2026-11-10 | STORY-006 | **Account status backend (KAN-109).** New AC-006.9 to AC-006.19: `PUT /api/v1/users/{userId}/status` on PostgreSQL, mirroring the MSW mock's checks and their order (404, MSG06, MSG56/MSG112, MSG59/MSG118, MSG01), the required Project and Space handovers with the eligibility of AC-007.9, activation, the account and history kept, audit, tenant isolation and a demo seed of a second Knowledge Manager. Contract unchanged; AC-006.1 to .8 unchanged | User (Dương), 10/11: audit as `ROLE_CHANGE`; keep Roles, Department and `MEMBER` rows on deactivation (the handed-over Project row as in AC-007.19); seed a second Knowledge Manager |
| 2026-11-10 | STORY-001 | **Reword AC-001.56 (KAN-296, Task 25a QA Q2, Q3, Q7).** Clause 1 no longer refuses a `sub` already bound to Account X when the token email matches a sub-less Account Y (the `sub` wins, Y is not modified); it applies only when binding a `sub` fails (different `sub` held, or the unique index); the bind is a conditional update, the later of two racing sign-ins loses; the WARN names the email-matched Account | Task 25a QA, user decisions A |
| 2026-11-09 | STORY-001 | Task 28 review (KAN-299): AC-001.59 (undo and `remove` find the IdP by the tag `tsolve.workspace-id`; the re-read covers every write to `tsolve-web`, with the `remove` and undo outcomes); AC-001.61 (names `manage-realm`) | Review of Task 28 (B1, N2, judgment call a); Hiếu accepted |
| 2026-11-09 | STORY-001 | Task 28 (KAN-299) QA decisions Q1-Q8: AC-001.57 (check/remove find objects by the Workspace-id tag; `siteName` is the slug); AC-001.58 (tag, copied `google-acme` broker settings, origin template, no update path for a different domain or slug); AC-001.59 (a lost earlier URI: throw, undo own objects, ERROR, no repair); AC-001.60 (which bean in `ops` and the web profile) | Hiếu's answers to the step-1 QA questions of Task 28 |
| 2026-11-09 | STORY-001 | **Reword AC-001.8 and AC-001.67 (KAN-300, Task 31 QA 2).** Probe on Keycloak 26.4.7: when the person cancels at Google (`error=access_denied`), Keycloak does not return it to the callback; it shows its own 400 page "Access denied when authenticating with Google". AC-001.8 drops the cancel example (it applies to errors Keycloak does return to the callback, for example `prompt=none` finding no Keycloak session); AC-001.67 adds "the person cancelled at Google" to the failures the themed page handles (MSG06 text and "Back to sign-in" link) | Task 31 QA 2, user decision A |
| 2026-11-09 | STORY-001 | **Reword AC-001.67 (KAN-300, Task 31 QA).** Remove Google `redirect_uri_mismatch` from the themed-page cases (Google answers on its own page and never redirects back); quote the MSG06 catalog text; the "Back to sign-in" link falls back to a neutral T-Solve URL kept in the theme when Keycloak does not know the client. AC-001.68 unchanged | Task 31 QA, Q1-Q6 answered by the user (all recommendations) |
| 2026-11-08 | STORY-007 | Reworded AC-007.12 and AC-007.20: the malformed `confirmTicketResolverRemoval` / handover-list check (400 MSG06) runs after the Admin checks of AC-007.15 and before the handover checks, as in the MSW mock and the KAN-110 code; the non-object body check stays first. No criterion added or removed | Task 34 review finding 1 (PR #170); user (Dương), 08/11: fix the spec to match the mock |
| 2026-11-07 | STORY-005 | **Add user backend (KAN-108).** New AC-005.9 to AC-005.17: `POST /api/v1/users` and `GET /api/v1/users/creation-options` on PostgreSQL, mirroring the MSW mock's validation order and codes (MSG01/02/03, MSG11/MSG111, MSG117), the company domain from `WorkspaceLookup`, the `WorkspaceEmailRegistry` port for MSG155 (interim accept-all), the audit event. Stores: `space` and `space_manager` (baseline names, one Knowledge Manager per Space) added by this change for the wiki module to reuse. Contract unchanged; AC-005.1 to .8 unchanged | User (Dương), 07/11: Q1 add the Space tables now, Q2 registry port with an interim accept-all, Q3 domain from `WorkspaceLookup` with an `identity-mock` fallback |
| 2026-11-07 | STORY-007 | **Update roles backend (KAN-110).** New AC-007.8 to AC-007.23: `GET /api/v1/users/{userId}`, `GET …/handover-options` and `PUT /api/v1/users/{userId}` on PostgreSQL, mirroring the MSW mock's checks and their order (404, MSG06, MSG01, MSG117, MSG56/MSG113, MSG59/MSG118, MSG78), the Project and Space handovers, membership changes, audit, tenant isolation and the demo seed of Projects. Stores: a partial unique index for one `PROJECT_MANAGER` per Project. Contract unchanged; AC-007.1 to .7 unchanged. Depends on KAN-108's `space` / `space_manager` | User (Dương), 07/11: all ten recommendations — name = Jira project key; Projects without a Project Manager left out of detail; history only in the audit log; DB index for one PM per Project; row locks; new Spaces and Department Active, retained HIDDEN Spaces allowed; a non-PM's Department stored as sent; KAN-109 as a separate feature next; mock seed of Projects; MSG56 reused for role removal |
| 2026-11-07 | STORY-004 | **User List backend (KAN-107).** New AC-004.9 to AC-004.18: `GET /api/v1/users` and `GET /api/v1/users/departments` against PostgreSQL in the bound Workspace's database (filters, sort, paging, 400/401/403, tenant isolation), the interim `identity-mock` sign-in of a configured Account and its demo seed. The frontend contract in `tsolve-api.yaml` is unchanged; AC-004.1 to AC-004.8 unchanged. Stores: the `user_role` table (baseline names; UUID keys like `app_user`) and `app_user.department_id` are added by this change, in the shape Task 26b describes, so Task 26b reuses them | User (Dương), 07/11 for the demo of 08/11: Q1 endpoint on `TSolveUser` + `TenantScope` with a profile-only mock filler (not a session filter; PR #119's `identity/session` files are not revived), Q2 add `user_role` and `department_id` now, Q3 the frontend pass-through is a separate quick change, Q4 mock-profile seed and a note to the identity owners (KAN-275) |
| 2026-11-05 | STORY-001, STORY-002 | **Sign-in on Keycloak (K1–K14, ADR-0003; step 2 of KAN-275).** Retired, ids never reused: AC-001.2, .4, .5 (replaced by .52–.55), AC-001.17 and .19 (the hand-off code), AC-001.35, .36, .37 and .39 (replaced by .69–.72 and .67–.68), AC-001.44, .45, .46, .47 (the `login.` sign-in cookie; replaced by .53), AC-001.49, .50 and AC-001.51 (the start cookie of the uncommitted Task 10 change is superseded and not approved in git). Reworded: AC-001.1, .6–.16, .18, .22, .28–.31, .38, .48; AC-002.1 (200 with `logoutUrl`, Q7). Unchanged: AC-001.3, .20, .21, .23–.27, .32–.34, .40–.43; AC-002.2–.7. New: AC-001.52–.72 (authorization request, redirect URI, no HTTP session, `sub` refusal, the provisioning port and its adapter, SSO limits, Keycloak hardening and mappers, the `tsolve-ops` realm, the theme, the Jira link confirm), AC-002.8. Requirements 1–3 and 6, NFR 3–5, Out of Scope and Interface Contracts reworded. AC-001.73 (a Workspace `PENDING_SIGN_IN` until a test sign-in) was written and retired the same day: Q4 revised, a Workspace is Active at creation, there is no `PENDING_SIGN_IN` status and no `activate` operation (the test sign-in is a runbook step) | KAN-275 plan: step-1 questions Q1 = B, Q2 = A, Q3 = A, Q4 = A, Q5–Q9 = A, Q10 = C, Q11–Q14 = A, Q15 (drop PR #119's filter), Q16 = A (Hiếu, 5/11) |
| 2026-11-04 | STORY-001 | **Login CSRF at `complete`.** Add AC-001.51: sign-in start on a Workspace site sets the host-only cookie `__Host-TSOLVE_START` (Max-Age 600), its hash travels state → hand-off code, and `complete` compares it in constant time, clears the cookie in every answer, and answers `/login?error=MSG141` (code still consumed, no session) when the cookie is missing or another browser's. Interface Contracts rows for `sign-in` and `complete` name the cookie (wording only). AC-001.17 to .19 are not reworded | KAN-232 Task 10 plan, Q7 (Hiếu, 4/11) |
| 2026-11-04 | new STORY-010; STORY-001 Requirement 8 and Interface Contracts | **The platform's `FirstAdminCreator` port (KAN-98, platform STORY-013).** New STORY-010 with AC-010.1…AC-010.8: `identity` implements `FirstAdminCreator.createFirstAdmin(workspaceId, email)` and returns the Account's `UUID`; the Account is created Active with the Role Admin in the bound Workspace's own database, in one transaction with its Role row; it does not claim the email again (the platform claimed it at step 4 of platform AC-013.1) and creates no password, token or invitation link; a wrong or unbound Workspace, a bad email or a duplicate Account is refused, creating nothing, so that platform AC-013.16 can undo the Workspace. Requirement 8 and the `Services` list of Interface Contracts name the port; Stores and Required from `platform` reworded (the port is settled; the first Admin is not created by a screen); Out of Scope adds the invitation email, the job and the Console. No existing criterion is changed, removed or renumbered | User decision of 4/11: the port belongs to `platform`'s `WorkspaceProvisioning`, `identity` implements it, `createFirstAdmin` returns the Account `UUID`, the first Admin is Active and invited by email, the email is claimed through the registry's `workspace_emails` (platform STORY-013: AC-013.13…AC-013.19; step-1 answers Q1…Q5 of KAN-98, all recommendations) |
| 2026-10-31 | STORY-009 | Draft KAN-112 Space handover criteria AC-009.1–009.9, reusing the UC-06/07 popup and atomic mutations | User selected frontend, MSW and an OpenAPI proposal pending backend integration; Jira requires every Space to be handed over before deactivation or role removal |
| 2026-10-29 | STORY-008 | Draft KAN-111 frontend/MSW Project handover criteria AC-008.1–008.9; extend requirement 10 and delivery exclusions, clarify that there is no standalone handover screen | User requested one branch per task from main, then selected waiting for KAN-109/110 to merge while preparing scope and spec; reuse their existing handover instead of duplicating it |
| 2026-10-25 | STORY-001..STORY-003 | Initial spec of the UC-01…03 slice: central sign-in through `login.` with Google OIDC, the session per Workspace site, the Platform Operator and Jira-link sign-ins, log out, My Profile with solution history. Written from Report3 (GBR-03, GBR-19, GBR-28, GBR-37, D1, D9, D13, D14, D22, D23, D36), Stories TS-020, TS-021, TS-023, TS-127 and the planning decisions Q1–Q16 of 25/10 | KAN-197 (Phase 1, multi-tenant baseline) |
| 2026-10-25 | — | UC-04…09 (View user list, Add Account, Update Account status, Update roles and Department, Hand over Projects, Hand over Spaces) will be added as STORY-004 onwards by their owner Phạm Tùng Dương (KAN-107…112) | One module, two owners (D40: the Jira assignee owns the Story) |
| 2026-10-25 | STORY-001, STORY-003 | Interface Contracts only: `MySolution.ticketId` is a UUID string (`format: uuid`); the Account table is `accounts` and the Roles table `account_roles`, each with a UUID `id` under the platform convention (platform AC-001.8); `jira_account_links` keeps its D1 name. No acceptance criterion added, reworded or removed (`SpaceRef` follows the fe-foundation contract) | Change request KAN-196 Q2 (the user, 25/10): UUID primary keys and plural table names in every module (Phan_cong v6 §1); SPEC-P1-7 |

| 2026-10-25 | STORY-004..007 | Initial frontend scope for KAN-107–110, with working MSW data | User requested frontend screens for their four In Progress Jira stories and selected MSW before backend integration |
| 2026-10-26 | STORY-004..STORY-007 | Merge the UC-04–07 frontend/MSW slice after main's unchanged STORY-001–003; renumber its AC ids to AC-004–007; add AC-004.8 for the 100-character search limit and align UserAccount ids with the UUID convention | User-requested KAN-107 review repair: preserve the other owner's sign-in/logout/profile specification and align the account contract with main |
| 2026-10-28 | STORY-001 | Reword Functional req. 1, AC-001.1, AC-001.4, AC-001.5, AC-001.29 and AC-001.35: the central sign-in origin comes from `TSOLVE_LOGIN_ORIGIN` and the Platform Console origin from `TSOLVE_ADMIN_ORIGIN` (the production URLs stay as examples). Reword AC-001.18: the session cookie is `__Host-TSOLVE_SESSION`. Reword AC-001.21, AC-001.28, AC-001.30 and AC-001.31 to name the configured Platform Console origin the same way, and AC-002.1 and the Interface Contracts row for `GET /api/v1/auth/complete` to use `__Host-TSOLVE_SESSION` (wording only); NFR 4 names `TSOLVE_LOGIN_ORIGIN`, `TSOLVE_ADMIN_ORIGIN` and `TSOLVE_SIGNING_KEY`. Reword AC-001.42: the Login codes are fe-foundation's list (MSG06, MSG09, MSG10, MSG122, MSG123, MSG141, without MSG07 and MSG120); MSG122 needs a valid `google_domain`; `error=MSG120` leaves the message area empty and the MSG120 full page shows instead | KAN-103 plan (Hiếu, 28/10): Q7 = A (NFR 4: hosts come from the environment; local dev and tests use other origins); Q2 = B (KAN-104: the session cookie is valid only on the company's own site, enforced by the browser); Q4 = A (agree with fe-foundation AC-012.3, AC-012.4 and AC-011.4) |
| 2026-10-31 | STORY-001 | Add AC-001.44–.47 (login CSRF: `authorize` sets the sign-in cookie `__Host-TSOLVE_SIGNIN` and accepts each state value once; the callback refuses a state value without the matching cookie and expires the cookie in every answer), AC-001.48–.49 (a Workspace with no Google domain is refused at sign-in start, `authorize` and the callback) and AC-001.50 (the state's Workspace no longer exists at the callback). Reword AC-001.2 (the state keeps the cookie hash and the "authorized" mark), AC-001.14 (the first step also covers the sign-in cookie and the state's Workspace), NFR 3 (the browser also holds the short-lived sign-in cookie), and the Interface Contracts rows for sign-in start, `authorize` and `callback`; reworded AC-001.1, .4, .14, .29, .31 (spec review) | Task 8 review (Hiếu, 29/10), design row 45; KAN-231 plan Q1–Q14 (Hiếu, 31/10); KAN-231 spec review (Hiếu, 31/10) |
| 2026-11-01 | STORY-003 | My Solutions grows to frame (d). Reword AC-003.6 (filters `status`, `projectId`, `from`, `to`; Ticket Resolver or Project Manager only), AC-003.7, AC-003.8, AC-003.9, AC-003.10 (401 for both My Solutions endpoints and the summary; `/me/spaces` stays open to every Employee), AC-003.11 (six columns, Latest decision, Date), AC-003.13 (MSG04 also when the filters match nothing) and AC-003.14 (MSG06 per failing part). Add AC-003.17 (403 MSG08 without the role), AC-003.18 (`GET /api/v1/me/solutions/summary`), AC-003.19 (filter semantics), AC-003.20 (section only for the role), AC-003.21 (six counters), AC-003.22 (three filters, URL state), AC-003.23 (Latest decision cell). Interface Contracts: `MySolution` + `projectId`, `latestDecision`; new `MySolutionSummary`, `ProjectRef`, `ReviewDecision`; the summary endpoint row; the list parameters. Dependency note: the written-ticket lookup also returns `latestDecision`, filters and counts; the Project Manager line now matches AC-003.20. AC-003.16 unchanged | KAN-238 plan; FE Lead 1/11 (all recommendations) |
| 2026-11-01 | STORY-003 | Add AC-003.15 (the Spaces card is always shown; spinner at once; MSG142 "No Spaces found" when "Spaces I can view" is empty) and AC-003.16 (the Projects card is always shown; MSG143 "Not a member of any Project." in place of the table). Reword AC-003.1 (the Projects list is read-only; its empty state is AC-003.16) and AC-003.3. Messages MSG142 and MSG143 are new. AC-003.11 to .13 (My Solutions) unchanged | Hiếu, 1/11 (KAN-237 QA): reverses plan decision Q4 for the Spaces and Projects cards only; Account rows and "Spaces I manage" keep Q4; My Solutions is for KAN-238 |
| 2026-10-31 | STORY-003 | AC-003.12 reworded: the Ticket ID, not the whole row, is the link (no shared DataTable change) | KAN-160 plan review; FE Lead 31/10 (R1 A, R1' A) |
| 2026-11-01 | STORY-003 | AC-003.14: a 403 on My Solutions shows MSG08 | KAN-238 Task 18 QA plan Q2; FE Lead 1/11 |
| 2026-11-04 | STORY-001 | Interface Contracts "Stores" wording only: the Database Tables baseline (Markdown companion `00-baseline/T-Solve_Database_Tables.md`; the source PDF is kept outside the repo) wins on names: keys are `id` (not `<table>_id`), the Registry's table is `workspace_email` (singular), `app_user.full_name` is at most 100 characters (was 255), and `app_user.first_sign_in_at`, `last_sign_in_at` and `hand_off_code` are additions the baseline lists. No acceptance criterion added, reworded or removed | KAN-235 Task 9b, Hiếu 04/11 |
| 2026-11-04 | STORY-001 | Interface Contracts "Stores" wording only: the Account table is `app_user`, the Roles table `user_role` and the hand-off table `hand_off_code`, singular with `<table>_id` keys (the KAN-33 DDL, platform AC-001.20); the Java names stay `Account`, `AccountRole`, `HandOffCode`. No acceptance criterion added, reworded or removed | KAN-235 Task 9b QA plan Q1 = A (Hiếu) |
| 2026-11-03 | STORY-001, STORY-002 | Align with the multi-tenant HLA (29/10). Reword AC-001.15 (the Account lookup runs in the Workspace's own database, reached only through the bound tenant context) and AC-002.4 (the session lives in the shared session store, and the 15-minute bound for `EXPIRED` stays). Reword NFR 5 (the two-Workspace tests use two databases), Out of Scope (the Tenant Resolver, the Tenant Context and Database Router and the per-database RLS guard → `platform`) and Required from `platform` (the Tenant Context bound before the transaction with no default fallback, the Registry lookup, the first-Admin invitation). Rewrite the Interface Contracts "Database" paragraph: one database per company, so `accounts`, `account_roles` and `jira_account_links` have no `workspace_id`; platform-wide email uniqueness goes through the Tenant Registry; sign-in states and hand-off codes live in the Platform / Tenant Registry database; sessions live in Redis. The Platform Console on `admin.` stays (AC-001.21, .28–.34, NFR 4). No criterion is added or removed | KAN-231 HLA change, step 2 (Hiếu, 3/11: Q1–Q4 = A); step-1 mismatches H1–H14 |
| 2026-11-12 | STORY-002 | AC-002.3: one sentence added, the reason is also `LOGOUT` when a new sign-in in the same browser ends a session that is still inside the limits of AC-001.23 (AC-001.18); the callback publishes the event for the old Workspace session it replaces (the old session's own Account id and Workspace id, only when `end` claims it, never for an Operator session; a session already past a limit is left to the sweep, so its event stays `EXPIRED`, AC-002.4). No criterion is added or removed | KAN-314 Task 27c, decision 1 of the review of PR #211 (Hiếu, 12/11): a replaced session published no event, so the chatbot's data for it would never be deleted |
| 2026-11-12 | STORY-002 | AC-002.3: one sentence added, the reason is also `DEACTIVATED` when the Account no longer exists (the session filter's Account-row-gone path, which answers 401 `MSG07`). No criterion is added or removed | KAN-312 Task 27b QA plan Q3 = B (Hiếu, 12/11) |
| 2026-11-18 | STORY-001 | **Add AC-001.78 (KAN-367, project-integration STORY-011).** `JiraAccountLinkLookup.linkedAccountIds` answers, for given ticket tracker account ids, the account each is linked to in the bound Workspace, whatever the account's status. No other criterion changed | project-integration STORY-011 must say why a linked person cannot be added (not Active, not a Ticket Resolver) |

## Decisions (Issue Assist redesign, WP-09, 05/12/2026)

User decisions of 05/12 (Q1–Q18, each the recommendation unless marked; ID12 revised and ID19 added after the review of PR #399). Terms: a **Project role** is an Account's
role in one Project, `PROJECT_MANAGER` or `MEMBER` in `project_membership`; a Project's **Resolvers** are its
Active Accounts with a `MEMBER` row; a **synchronised Account** is one whose source is Jira.

| Id | Topic | Decision |
|----|-------|----------|
| ID1 | Who owns Project roles (Q1) | `identity` owns who is a Project Manager or a Resolver of a Project and offers the port `ProjectRoles`; `project-integration` implements the tracker's `ProjectResolvers` from `ProjectRoles` plus its own default Resolver (to be confirmed with WP-07, Đặng Tấn Bình, on the PR). |
| ID2 | Source of Project roles (Q2) | Jira project roles. The Admin maps a Jira project role to a Project role; the synchronisation writes `project_membership`, read-only, labelled "From Jira" (ADR-0005). WHILE no Jira project role is mapped, the members are chosen on Project Detail instead (ID20, 27/12). |
| ID3 | Project Managers per Project (Q3) | Several: every person of a role mapped to Project Manager is a Project Manager of the Project. The rule "at most one `PROJECT_MANAGER` row per Project" is dropped. |
| ID4 | Workspace Roles PROJECT_MANAGER and TICKET_RESOLVER (Q4) | Derived: an Account holds PROJECT_MANAGER while it is a Project Manager of at least one Project and TICKET_RESOLVER while it is a Resolver of at least one Project; both read-only. The Admin assigns only ADMIN and KNOWLEDGE_MANAGER by hand (story 74). |
| ID5 | Department of an Account (Q5) | From the Jira groups mapped to Departments, read-only. One mapped Department → that Department; mapped groups naming two or more Departments → no Department and the mark "Department conflict"; none → no Department. |
| ID6 | Who is synchronised (Q6) | A Jira user of account type `atlassian`, active, whose email Jira returns, on the Workspace's company domain, and that no other Workspace holds (`workspace_email`). Every other user is skipped and listed with its reason. |
| ID7 | When (Q7, Q8; Q7 not the recommendation) | Every 15 minutes (`IDENTITY_JIRA_SYNC_INTERVAL_MINUTES`, default 15) and on the Admin's "Sync now". No Jira event: "locked at once" means at the next run, at most one interval later. |
| ID8 | Locked state (Q9) | A user who leaves the synchronised set becomes `DEACTIVATED` with the reason `REMOVED_FROM_JIRA`; the Admin cannot reactivate it while it is still outside the set; the synchronisation reactivates it when it comes back. No new status. |
| ID9 | Hand-over on lock (Q10) | The synchronisation opens a hand-over of the Spaces of which the user was the only Active Knowledge Manager; the Admin completes it with the existing Hand Over Responsibilities popup. No recipient is guessed. Projects need no hand-over (ID2). |
| ID10 | The last Active Admin (Q11) | Never locked by the synchronisation: it stays Active, the run reports a warning and records it in the Audit Log, and it is locked by the first run that finds another Active Admin. |
| ID11 | Project Manager change (Q12, story 77) | When a run removes a Project Manager from a Project, the recipients are the Project Managers added by that run, else the Project Managers who remain. identity publishes `ProjectHandedOver` (for `knowledge-gap`) and calls `NotificationService.notify` with PROJECT_HANDED_OVER for the previous Project Manager and the recipients. The review queue is per Project and follows by itself. A Project left with no Project Manager is handed over when a later run gives it one. |
| ID12 | Add user (Q13, revised 05/12 after the review of PR #399) | Kept as a fallback for a person the synchronisation cannot add. An Account added by hand has source T_SOLVE, the Roles Employee plus Admin and Knowledge Manager as chosen (never Project Manager or Resolver here: these follow its Projects, ID4, ID20) and an optional Department, all editable. WHEN its email later appears in the synchronised set, the run matches it by email and takes it over (source JIRA, its synchronised fields read-only); until then the run never deactivates it. |
| ID13 | Full name (Q14) | From Jira's display name for a synchronised Account; Google no longer overwrites it. An Account not yet matched (the first Admin) keeps the Google name. |
| ID14 | Category mapping (Q15) | Owned here, on the same Jira mapping screen; `project-integration` reads it through `ProjectCategoryDepartments`. |
| ID15 | Jira account link (Q16; not the recommendation) | The synchronisation records the link of every matched user; the manual link confirmation (UC-59 flow) is retired. `JiraAccountLinkLookup` is unchanged. |
| ID16 | Audit (Q17) | One `ROLE_CHANGE` audit event per Account the run creates or changes, actor "Jira sync", with the values before and after; one per mapping change; nothing for a run that changes nothing. |
| ID17 | Groups inside a Jira project role (Q18) | Expanded: the members of a group actor of a mapped role get the Project role, as Jira grants it. |
| ID18 | Both roles in one Project | A person mapped to Project Manager and to Resolver in the same Project is its Project Manager only. While no Jira project role is mapped, the synchronisation changes no `project_membership` row, so a Workspace is not emptied before its Admin maps the roles. |
| ID19 | Deactivating a Project Manager (05/12, review of PR #399) | An Admin cannot deactivate an Account while it is the only Active Project Manager of an `ACTIVE` Project: the backend answers 409 `MSG_NEW_IDENTITY_2` naming those Projects. The Project Manager is changed in Jira and synchronised ("Sync now"); T-Solve hands over no Project itself (ID2). A deactivation by the synchronisation (ID8) is not blocked: the person has left Jira's roles in the same run. |
| ID20 | One source of Project members (27/12, KAN-675) | WHILE at least one Jira project role is mapped, only the synchronisation writes `project_membership`. WHILE none is mapped, only project-integration's Members tab does, through `ProjectMembers` (STORY-017). Mapping the first role replaces the members chosen in T-Solve at the next run, after a warning (AC-012.12). |

## Requirements

Planning note, 2026-10-29: the user selected waiting for KAN-109 and KAN-110 to merge into `main`, while preparing KAN-111 scope and spec now. STORY-008 requires approval of this version. On 2026-10-30 the user requested continuing KAN-111 while KAN-110 approaches main: verify the KAN-109 caller first on merged main; the KAN-110 caller and final completion still require KAN-110 on main. It does not authorize backend work or advancing KAN-112.

### Functional
1. People sign in only with a Google account of their company's Google domain, through Keycloak 26.x (realm `tsolve`, at
   `TSOLVE_LOGIN_ORIGIN`, `https://login.tsolve.io.vn` in production), which brokers to Google. Keycloak replaces the
   sign-in pages that `identity` built on `login.`: the backend no longer serves `login.`, keeps no signed state value
   and no hand-off code, and has no hand-written OIDC client (K1, K7, K12; ADR-0003). Each Workspace site is an OIDC
   client of Keycloak (the confidential client `tsolve-web`, PKCE `S256`, the site's own redirect URI) and the sign-in
   ends on that site's own callback (GBR-03, GBR-37, D9).
2. Sign-in has two targets (the third, a Jira account link confirmed on the Workspace site, is retired: the Jira synchronisation records the link, decision ID15):
   - a Workspace, started from its Workspace site, through the realm `tsolve`, one Keycloak Organization and one Google
     identity provider per Workspace (K2, K3);
   - the Platform Console, started from `admin.` through the separate realm `tsolve-ops`, with a second factor, and
     allowed only for an allow-listed email (D13, D36, Q1);
3. After a Workspace sign-in the callback on the Workspace site creates the session itself; there is no hand-off. The
   session is valid only on that Workspace site and never on `admin.`; an Operator session is valid only on `admin.`
   (GBR-03, D13). A session ends after 8 hours, or after 60 minutes without activity (MSG07); Keycloak's own SSO
   session has the same limits, so an expired session never signs in again silently (K9).
4. Each request re-reads the Account. A Deactivated Account loses its session at once. A Role change applies from
   the next request (GBR-03, TS-027).
5. After sign-in the browser opens `returnTo` or `/`. The landing page per Role and the Workspace Setup redirect
   are fe-foundation AC-003.1 and AC-003.2 (not repeated here).
6. Logging out ends the server session and Keycloak's SSO session (RP-initiated logout, K10). The chat history of the session is cleared in the browser by
   fe-foundation AC-008.1 and chatbot AC-002.7, and on the server through the `SessionEnded` event of this
   module (UC-02, GBR-36).
7. My Profile shows the account information from the session (`/me`), the Spaces the user manages and can view,
   and the Tickets whose Solution the user wrote, with their status (UC-03, TS-127).
8. This slice creates the Account store that sign-in reads: email, full name, status, Roles, the Department of a
   Project Manager, and the sign-in times. The UC-04…09 stories extend it (decision Q8). The full name comes from
   Google at every sign-in (decision Q7). The first Admin Account of a new Workspace is created in the same store,
   through the port `FirstAdminCreator` that `platform` declares and this module implements (STORY-010; platform
   AC-013.14).

9. Implement the Admin User List (1.3.1), User Detail (1.3.2, creation and editing), and required Hand Over Responsibilities popup (1.3.3).
10. Follow KAN-107, KAN-108, KAN-109 and KAN-110 as read from the signed-in user's Jira board on 2026-10-25. KAN-111, inspected in Jira on 2026-10-29, extends that frontend/MSW delivery with explicit Project-handover criteria in STORY-008. KAN-112, inspected in Jira on 2026-10-31, adds Space handover in STORY-009 using MSW and the proposed OpenAPI contract pending backend integration; STORY-001–003 keep their separately specified backend and authentication scope.
11. Use the existing English screen names, shared UI kit, message catalog, role guards, form validation and registered routes.
12. Use generated API hooks with TanStack Query and realistic, mutable MSW handlers. Mock checks demonstrate business rules; they do not establish production security guarantees.
13. Users, Project roles and Departments come from Jira, one way (ADR-0005, decisions ID1–ID18): the Admin maps Jira
    project roles, Jira groups and Jira project categories (STORY-012); a synchronisation every 15 minutes and on
    "Sync now" creates, updates, locks and reactivates Accounts matched by email (STORY-013); the synchronised fields
    are read-only and labelled "From Jira", and only Admin and Knowledge Manager are assigned by hand (STORY-014);
    "Add user" stays as a fallback for a person the synchronisation cannot add (decision ID12).
14. identity tells other modules who the Project Managers and Resolvers of a Project are, and which Department a
    Jira project category maps to (STORY-015), and hands a Project over when its Project Manager changes (STORY-016).

### Non-Functional
1. Every acceptance criterion has a test whose name cites its id. Backend: JUnit `…_AC_001_1`. Web app: `it`
   names start with the id. `sdd.ts trace identity` passes for STORY-001…003.
2. `mvn verify` passes on every commit. The frontend `verify` passes too: `format:check`, `lint`,
   `typecheck`, `test`, `build`, and `generate:api` with no diff.
3. No token, ID token, Google credential or authorization-request value is kept in browser storage. The browser
   holds only the HttpOnly session cookie and, during a sign-in, the short-lived HttpOnly cookie
   `__Host-TSOLVE_AUTHREQ`, whose random value is neither a token nor a state value (AC-001.53). The ID token stays
   on the server, inside the session, as the `id_token_hint` (AC-001.18).
4. Secrets and hosts come only from the environment, with no default (architecture: Configuration):
   - `TSOLVE_LOGIN_ORIGIN` (Keycloak's public origin; `https://login.tsolve.io.vn` in production)
   - `TSOLVE_ADMIN_ORIGIN` (the Platform Console origin; `https://admin.tsolve.io.vn` in production)
   - `KEYCLOAK_WEB_CLIENT_SECRET` (the secret of the client `tsolve-web`; the client id is fixed) and
     `KEYCLOAK_CONSOLE_CLIENT_SECRET` (the client `tsolve-console` of the realm `tsolve-ops`)
   - `PLATFORM_OPERATOR_EMAILS` (the allow-list, a comma-separated list)
   - `TENANT_METRICS_INTERVAL_MINUTES` (how often the metrics of AC-001.81 and AC-013.23 are refreshed; default 15)
   - `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD`
   - only in the profiles that create or remove Workspaces (`ops`, the Platform Console; AC-001.61):
     `KEYCLOAK_ADMIN_CLIENT_SECRET` (the client `tsolve-provisioner`), `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET`
   - `TSOLVE_SIGNING_KEY` and the `tsolve.oidc.google.*` endpoints no longer exist (K12). At start the backend reads
     the discovery document of each realm at the issuer it puts in tokens and refuses to start when it cannot (R11).
5. Two-Workspace tests cover the session and sign-in rules: AC-001.7, AC-001.11, AC-001.15, AC-001.20 and AC-001.32.
   Each uses two Workspaces, each with its own database (or the Database Router test double), Accounts of the same
   Roles, and, for the sign-in, two Google identity providers of one Keycloak (Testcontainers, brokering to the
   WireMock fake issuer; CI never calls Google, K14).
6. Error bodies follow be-foundation (`ProblemDetail` with a Report3 `code`). Sign-in failures are redirects with
   a code, never backend text.

7. THE frontend SHALL render these screens at the project's minimum desktop viewport of 1366 × 768 without inaccessible actions or clipped form controls.
8. THE frontend SHALL provide keyboard-accessible controls, visible field labels, pending states, and disabled duplicate submission controls.
9. THE frontend SHALL keep server data in TanStack Query and filters, sorting and pagination in URL search parameters.
10. THE implementation SHALL add no npm dependencies and reuse existing feature, API generation, form and UI patterns.

## User Stories

### STORY-001: Sign in with Google through Keycloak
- As an Employee, I want to sign in with my company Google account on my company's Workspace site and land on the
  page of my Roles, so that I use T-Solve without a separate password and only in my own Workspace. (KAN-103
  central sign-in, KAN-104 session per Workspace site and Login screen.)
- Acceptance:
  - AC-001.1: WHEN a browser opens `GET /api/v1/auth/sign-in` on a Workspace site whose Workspace passes AC-001.48, THE backend SHALL save an authorization request for the Workspace that the platform resolved from the host (AC-001.53) and answer 302 to the authorization endpoint of the Keycloak realm `tsolve` (`TSOLVE_LOGIN_ORIGIN` + `/realms/tsolve/protocol/openid-connect/auth`; `https://login.tsolve.io.vn` in production), without a signed-in user.
  - AC-001.3: WHERE `returnTo` is given to the sign-in start, THE backend SHALL keep it only if it is a relative path of the same site (one leading `/`, not `//`, no scheme, no host) and SHALL use `/` otherwise.
  - AC-001.6: IF the callback on a Workspace site gets no `__Host-TSOLVE_AUTHREQ` cookie, or a cookie or `state` value that matches no saved authorization request (unknown, expired, already used, or another browser's), or a saved request whose Workspace is not the Workspace of the callback's host, THEN THE backend SHALL redirect to `/login?error=MSG141` on that site, create no session, change no Account and record no Jira account link (GBR-03).
  - AC-001.7: THE callback SHALL take the target Workspace only from the Workspace that the platform resolved from the host and the saved authorization request, and SHALL ignore every other parameter, header or cookie that names a Workspace or a site (GBR-03, GBR-37).
  - AC-001.8: IF Keycloak returns an `error` to the callback (for example `prompt=none` finding no Keycloak session), with a valid saved authorization request, THEN THE backend SHALL redirect to `/login?error=MSG06` on that Workspace site and create no session.
  - AC-001.9: IF the code exchange with Keycloak fails, or the ID token fails verification (signature, issuer equal to the realm `tsolve`, audience `tsolve-web`, expiry, nonce, or `email_verified` not true), THEN THE backend SHALL redirect to `/login?error=MSG06` on the Workspace site and create no session.
  - AC-001.10: IF the callback's Workspace is not Active, THEN THE backend SHALL redirect to `/login?error=MSG120` on its Workspace site and create no session.
  - AC-001.11: IF the ID token's `organization` claim does not name the Keycloak Organization of the callback's Workspace, or its `hd` claim is missing or differs (ignoring case) from the Workspace's Google domain, THEN THE backend SHALL redirect to `/login?error=MSG122&google_domain=<the Workspace's Google domain>` on its Workspace site and create no session (GBR-03, D22); both claims are required.
  - AC-001.12: IF the Workspace's database has no Account whose Keycloak `sub` equals the token's `sub` and no Account with no `sub` yet whose email equals the verified email (compared ignoring case), THEN THE backend SHALL refuse the sign-in with MSG09 through the Keycloak end-session URL (AC-001.84) and create no session.
  - AC-001.13: IF the matched Account is Deactivated, THEN THE backend SHALL refuse the sign-in with MSG10 through the Keycloak end-session URL (AC-001.84) and create no session.
  - AC-001.14: THE callback SHALL check a Workspace sign-in in this order and report only the first failure: the saved authorization request (MSG141; AC-001.6), the Keycloak result and ID token (MSG06; AC-001.8, AC-001.9), the Organization and `hd` (MSG122), Workspace Active (MSG120), the Account match (MSG09; AC-001.12, AC-001.56), Account Active (MSG10).
  - AC-001.15: THE callback SHALL look up the Account only in the database of the callback's Workspace, reached through that Workspace's tenant context bound before the transaction, so an Account of another Workspace is never found or changed (GBR-37).
  - AC-001.16: WHEN every check of AC-001.14 passes, THE backend SHALL:
    - match the Account by `sub`, or, on a first sign-in only, by the verified email, and bind the token's `sub` to that Account (AC-001.12, D14);
    - set the Account's full name from the `name` claim (unchanged when the claim is empty) only WHILE the Account's source is T-Solve; a synchronised Account keeps its full name from Jira (decision ID13, AC-013.6);
    - record the sign-in time, and the first sign-in time when the Account has none;
    - create the session of AC-001.18 at once, with no hand-off code.
  - AC-001.18: WHEN the sign-in of AC-001.16 succeeds, THE backend SHALL:
    - create a new session with a new session id in Redis for that Account and Workspace, and keep the ID token inside it as the `id_token_hint` for AC-002.1;
    - set the cookie `__Host-TSOLVE_SESSION` (HttpOnly, Secure, SameSite=Lax, Path `/`, no Domain attribute; with the `__Host-` prefix the browser refuses the cookie otherwise, so it is sent only to that host);
    - redirect to the kept `returnTo`, or to `/` when there is none.
  - AC-001.20: IF a request to a Workspace site carries a session created on the Workspace site of another Workspace, THEN THE backend SHALL answer 401 with `code` `MSG123`, not run the endpoint, and not end that session (GBR-03).
  - AC-001.21: IF a request to the configured Platform Console origin (`https://admin.tsolve.io.vn` in production) carries a Workspace session, THEN THE backend SHALL answer 401 with `code` `MSG123` and not run the endpoint (D13).
  - AC-001.22: THE backend SHALL treat a request to `api.` as having no session, whatever session cookie it carries; `login.` is served by Keycloak and a request that still reaches the backend with that host SHALL be treated the same way (K1).
  - AC-001.23: IF a request carries a session created more than 8 hours ago, or whose last activity was more than 60 minutes ago, THEN THE backend SHALL end the session and answer 401 with `code` `MSG07` (GBR-03).
  - AC-001.24: WHEN a request with a valid session comes without the header `X-TSolve-Background: 1`, THE backend SHALL count it as activity and restart the 60-minute limit.
  - AC-001.25: WHEN a request with a valid session carries the header `X-TSolve-Background: 1`, THE backend SHALL answer it as usual but SHALL not count it as activity. The 8-hour limit applies to it as well (decision Q6: polling and real-time updates do not keep a session alive).
  - AC-001.26: WHEN a request carries a valid Workspace session, THE backend SHALL re-read the Account at that request and put a `TSolveUser` with its current id, email, full name and Roles in the security context (be-foundation AC-002.2), so a Role change applies from the next request.
  - AC-001.27: IF the Account of a Workspace session is Deactivated, THEN THE backend SHALL end the session at its next request and answer 401 with `code` `MSG10` (GBR-03).
  - AC-001.28: WHEN a browser opens `GET /api/v1/auth/sign-in` on the configured Platform Console origin (`https://admin.tsolve.io.vn` in production), THE backend SHALL save an authorization request naming the Platform Console (AC-001.53) and answer 302 to the authorization endpoint of the Keycloak realm `tsolve-ops`, for the client `tsolve-console`, with PKCE `S256`, a state value, a nonce, and the redirect URI `/api/v1/auth/callback` on `TSOLVE_ADMIN_ORIGIN` (D13).
  - AC-001.29: WHEN the checks of AC-001.6, AC-001.8 and AC-001.9 pass for a Platform Console sign-in against the realm `tsolve-ops` and the verified email is in `PLATFORM_OPERATOR_EMAILS` (compared ignoring case), THE backend SHALL create an Operator session at that callback on `admin.`, with no hand-off code, set `__Host-TSOLVE_SESSION` as AC-001.18 says, and redirect to the kept `returnTo` or `/`. The session SHALL have no Account, no Workspace and none of the five Roles, and THE backend SHALL answer 403 with `code` `MSG08` to an Operator session on `admin.` for every request outside the Console list (`POST /api/v1/auth/logout` only, matched exactly by method and path), not only `/api/**`, whatever the endpoint's own Role check.
  - AC-001.30: IF the verified email of a Platform Console sign-in is not in the allow-list, THEN THE backend SHALL redirect to `/login?error=MSG135` on the configured Platform Console origin and create no session (GBR-03).
  - AC-001.31: IF Keycloak returns an error, or the code exchange or the ID token check fails, for a Platform Console sign-in whose saved authorization request is valid, or IF the callback on `admin.` has no saved authorization request, or one that is expired or was saved for another site, THEN THE backend SHALL redirect to `/login?error=MSG06` on the configured Platform Console origin and create no session.
  - AC-001.32: IF a request to a Workspace site carries an Operator session, THEN THE backend SHALL answer 401 with `code` `MSG123` and not run the endpoint (D13).
  - AC-001.33: IF a request carries an Operator session whose email is no longer in the allow-list, THEN THE backend SHALL end the session and answer 401 with `code` `MSG135`.
  - AC-001.34: THE backend SHALL apply the limits of AC-001.23 to AC-001.25 to Operator sessions as well.
  - AC-001.40: THE Login screen (1.1.1) SHALL show one button "Sign in with Google" and a message area, and no email, password or sign-up field.
  - AC-001.41: WHEN the user clicks "Sign in with Google", THE Login screen SHALL start the sign-in through fe-foundation's `startSignIn` with the `returnTo` of the Login URL.
  - AC-001.42: WHEN the Login URL has `error` set to MSG06, MSG09, MSG10, MSG122, MSG123 or MSG141, THE Login screen SHALL show that message's catalog text in its message area, as given by fe-foundation's `useSignInMessage` (AC-012.3), with `{google_domain}` filled in from `google_domain` for MSG122. MSG122 SHALL be shown only with a valid `google_domain` (fe-foundation AC-012.4). `error=MSG120` SHALL leave the message area empty; on a suspended Workspace the web app shows the MSG120 full page instead (fe-foundation AC-011.4). `state=MSG09` or `state=MSG10` without `error` SHALL show that message (AC-001.84, fe-foundation AC-012.3).
  - AC-001.84: WHEN the callback refuses a Workspace sign-in with MSG09 or MSG10, THE backend SHALL redirect to the end-session URL of the realm `tsolve` built as in AC-002.8 from the verified ID token of that callback, with `post_logout_redirect_uri` set to `/login` on the same Workspace site and `state` set to that code, so that Keycloak ends its SSO session, returns the browser to `/login?state=MSG09` or `/login?state=MSG10`, and the next sign-in does not reuse the refused account. The redirect SHALL carry `Cache-Control: no-store`, and THE backend SHALL never log the URL.
  - AC-001.43: IF the Login URL has an `error` value that is not one of the codes of AC-001.42, THEN THE Login screen SHALL show an empty message area.
  - AC-001.48: IF `GET /api/v1/auth/sign-in` on a Workspace site resolves a Workspace that has no Google domain or has no Keycloak Organization id, THEN THE backend SHALL answer 302 to `/login?error=MSG141` on that Workspace site, create no authorization request, and log a `WARN` entry that names only the Workspace id.
  - AC-001.52: THE authorization request that sign-in start sends to Keycloak SHALL carry `client_id` `tsolve-web`, `response_type` `code`, `scope` `openid email profile`, a random `state` value, a random nonce, a PKCE `S256` code challenge, the redirect URI of AC-001.54 and `kc_idp_hint` set to `google-<slug>` (the alias of AC-001.58), and the PKCE verifier and the nonce SHALL stay on the server (K5, K7, D9).
  - AC-001.53: THE backend SHALL keep each authorization request only on the server, in Redis, under a key that is the SHA-256 of a random 32-byte value (base64url) that sign-in start sets in the cookie `__Host-TSOLVE_AUTHREQ` (HttpOnly, Secure, SameSite=Lax, Path `/`, no Domain attribute, Max-Age 600 seconds) in the same 302, sent with `Cache-Control: no-store`; the request SHALL hold the target, the Workspace id, the state, the nonce, the PKCE verifier and the kept `returnTo`, SHALL be read and deleted in one step so that it is usable once, and the callback SHALL expire the cookie (`Max-Age=0`) in every answer it gives.
  - AC-001.54: THE backend SHALL send and accept, as the redirect URI of a Workspace sign-in, only `https://<slug>.tsolve.io.vn/api/v1/auth/callback` of the Workspace site that started it (the site's own origin, exact match, no wildcard), and SHALL answer 404 to the callback path on any host that is neither a Workspace site nor the Platform Console origin (K5).
  - AC-001.55: THE sign-in start and the callback SHALL create no replica-local HTTP session and keep no `SecurityContext` outside Redis, so that any API replica can answer the callback (K7).
  - AC-001.56: IF binding the token's `sub` to the Account matched by email fails, because that Account already holds a different `sub` or the `sub` is already held by another row (the unique index), THEN THE backend SHALL refuse the sign-in with MSG09 through the Keycloak end-session URL (AC-001.84), create no session, change no Account, and log one `WARN` entry that names only the Account id the bind was tried on; the bind is a conditional update (`WHERE id = :id AND keycloak_sub IS NULL`), so of two racing first sign-ins the later loses; when the token's `sub` is already bound to an Account, the user signs in as that Account and an Account with the same email and no `sub` is not modified (K8, Q11).
  - AC-001.74: IF the Account step of the callback fails itself (the database is unavailable, `AccountSignInService.signIn` throws, or the verified ID token has `email_verified` true but no `email`), THEN THE callback SHALL redirect to `/login?error=MSG06` on its Workspace site, expire the sign-in cookie (AC-001.53), create no session, log one `ERROR` entry that names only the Workspace id (no email, no `sub`, no name) and never answer with a 500; the order and the first-failure rule of AC-001.14 are unchanged.
  - AC-001.57: THE identity module SHALL declare the port `WorkspaceSignInProvisioner` with `provision(workspaceId, siteName, googleDomain)`, which returns the Keycloak Organization id, `check(workspaceId)`, which reports which of the four Keycloak objects of AC-001.58 exist, and `remove(workspaceId)`, which the platform's `WorkspaceProvisioning` calls when it creates, checks, undoes or removes a Workspace (K6); `siteName` is the `<slug>` of AC-001.58, and `check` and `remove` take only the Workspace id and find the Organization and the identity provider by the tag that `provision` put on them (AC-001.58).
  - AC-001.58: WHEN `provision` runs, THE Keycloak adapter SHALL create through the Keycloak Admin REST API, in the realm `tsolve`: one Organization whose domain is the Workspace's Google domain; one Google identity provider with the alias `google-<slug>`, the Google client id and secret of the provisioning profile, `hostedDomain` set to the Workspace's Google domain and the link to that Organization, hidden on the login page; and, in the client `tsolve-web`, the exact redirect URI of AC-001.54 and the post-logout redirect URI `https://<slug>.tsolve.io.vn/login` (K2, K3, K5). The Organization alias SHALL be the `<slug>`; the Organization SHALL carry the attribute `tsolve.workspace-id` and the identity provider SHALL carry the config key `tsolve.workspace-id`, both set to the Workspace id. The identity provider SHALL copy the broker settings of `google-acme`: type `google`, first-broker-login flow `tsolve first broker login`, the `hd` identity provider mapper, `trustEmail` true and `syncMode` IMPORT (AC-001.64, AC-001.65). The origin `https://<slug>.tsolve.io.vn` of the two URIs SHALL come from the configured template `TSOLVE_SITE_ORIGIN_TEMPLATE` (production `https://{slug}.tsolve.io.vn`; dev and tests `http://{slug}.localhost:8080`). WHEN `provision` runs for a Workspace that is already provisioned with a different Google domain or slug, THE adapter SHALL throw and change nothing (no update path).
  - AC-001.59: THE Keycloak adapter SHALL run `provision` and `remove` one at a time (an advisory lock), SHALL read the client `tsolve-web` again after each write to its redirect URI list and verify that every earlier URI is still there, and IF a step fails THEN SHALL delete the objects it created in reverse order and throw, each delete idempotent and finding the identity provider by its tag `tsolve.workspace-id` (the Workspace id), not by the alias `google-<slug>`, so that the platform can undo the Workspace (K6, Q12). IF the re-read finds an earlier URI missing, THEN THE adapter SHALL throw, delete only this Workspace's own objects, log one ERROR that names the lost URIs, and SHALL NOT put them back (the runbook restores them). "Each write to its redirect URI list" covers every write the adapter makes to `tsolve-web`, including those of `remove` and of the undo: IF the re-read after a write of `remove` finds an earlier URI missing, THEN THE adapter SHALL log one ERROR that names the lost URIs, SHALL NOT repair them, and SHALL throw; IF the re-read after a write of the undo finds one missing, THEN THE adapter SHALL log the ERROR and SHALL still run the remaining undo steps.
  - AC-001.60: WHILE the platform's provisioning does not exist or no Keycloak Admin credential is configured, THE identity module SHALL provide a no-op bean of the port that creates nothing and returns no Organization id, so that the backend starts and Workspace sign-in is refused under AC-001.48 (K6). In the `ops` profile with the `tsolve-provisioner` secret, `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` all set, THE Keycloak adapter SHALL be wired; with any of them missing THE no-op bean SHALL be wired and one WARN SHALL name the missing variable; a Workspace web profile SHALL always get the no-op bean.
  - AC-001.61: THE Keycloak adapter SHALL authenticate with a dedicated confidential client `tsolve-provisioner` whose service account holds only the realm-management roles for identity providers, clients, organizations and users plus `manage-realm`, the one broader role Keycloak 26.4 requires for the Organization API, and THE Google client id and secret and the `tsolve-provisioner` secret SHALL be loaded only in the profiles that create or remove Workspaces (`ops` and the one that serves the Platform Console), never by a process that serves a Workspace site (K6, Q14, Q16).
  - AC-001.62: WHEN `remove(workspaceId)` runs, THE Keycloak adapter SHALL delete the Google identity provider, the two redirect URIs, the Keycloak users of the Organization and the Organization, and a call for a Workspace that has none of them SHALL succeed and change nothing (K6, R12).
  - AC-001.63: THE Keycloak realm `tsolve` SHALL have an SSO Session Max of at most 8 hours and an SSO Session Idle of at most 60 minutes, so that an expired T-Solve session never signs in again silently (K9).
  - AC-001.64: THE Keycloak realm `tsolve` SHALL allow no self-registration and no username and password form, SHALL hide every identity provider on its login page, SHALL use a first-broker-login flow that creates the user automatically, shows no profile review and never links to an existing user by email, SHALL add each new user to the Organization of the identity provider, and SHALL have brute-force detection on; WHEN the authorization request has no `kc_idp_hint`, THE login page SHALL list no identity provider and no form (K13, Q13).
  - AC-001.65: THE Keycloak client `tsolve-web` SHALL be confidential, SHALL require PKCE `S256`, and SHALL map the Organization (`organization` claim) and the Google `hd` attribute into the ID token, so that a token without them is refused by AC-001.11 (K5, Q10).
  - AC-001.66: THE Keycloak realm `tsolve-ops` SHALL have one Google identity provider without `hd`, no tenant identity provider, no self-registration, no username/password login form, brute-force detection on, an SSO Session Max of at most 8 hours and an SSO Session Idle of at most 60 minutes, a required second factor (TOTP or WebAuthn) for every user, and the confidential client `tsolve-console` with PKCE `S256` and the exact redirect URI `TSOLVE_ADMIN_ORIGIN` + `/api/v1/auth/callback` (Q1).
  - AC-001.67: THE Keycloak login and error pages SHALL use the minimal T-Solve theme, and WHERE Keycloak cannot hand a failure back to the callback (an expired Keycloak login session, an unknown identity provider hint, a Keycloak internal error, the person cancelled at Google), THE themed page SHALL show the MSG06 text "Something went wrong. Please try again later." and a "Back to sign-in" link to the base URL of the client that started the request, or to the neutral T-Solve base URL kept in the theme when Keycloak does not know the client (K13, Q6). Google's own `redirect_uri_mismatch` page is never reached by Keycloak or the callback and is not a themed-page case.
  - AC-001.68: THE Keycloak theme SHALL load no script and no resource from a host other than Keycloak's own and SHALL show no link to any Workspace site except that "Back to sign-in" link (K13).
  - AC-001.76: WHEN a request carries a valid Workspace session, THE backend SHALL bind the Workspace of that session (the Workspace id the session holds, after the host check of AC-001.20 has passed) through `TenantScope` for the rest of that request and SHALL remove the binding when the request ends, also when the endpoint throws, so the endpoint reads only that Workspace's database. A request with no valid Workspace session (anonymous, an Operator session, or the hosts `api.` and `login.`) SHALL get no binding, and no default Workspace is ever bound. IF a signed-in request reaches code that needs the Workspace and none is bound, THEN THE backend SHALL answer 500 with `code` `MSG06`, never another Workspace's data (decision of KAN-298: `WebSessionFilter` makes the binding; AC-004.16 states the same 500 for the user list).
  - AC-001.77: WHEN another module asks `JiraAccountLinkLookup` for the Account linked to a ticket tracker account, THE backend SHALL answer, in the Workspace bound by `TenantScope`, the Account of that ticket tracker account's `jira_account_links` row when the Account is Active, and nothing when there is no row or the Account is not Active.
  - AC-001.78: WHEN another module asks `JiraAccountLinkLookup.linkedAccountIds` for a set of ticket tracker account ids, THE backend SHALL answer, in the Workspace bound by `TenantScope`, the account id that each linked one is linked to, whatever the account's status, and nothing for the ids that are not linked.
  - AC-001.79: THE backend SHALL keep at most one Jira account link per Account in a Workspace (`account_id` unique in `jira_account_links`) and one per ticket tracker account. WHEN the Jira synchronisation records the link of a matched Account (AC-013.6) while that Account or that ticket tracker account has another link, THE backend SHALL remove the earlier link and record the new one in one transaction, except in the conflict cases of AC-013.25, where the user is skipped and every existing link is kept; IF the new link cannot be recorded, THEN THE backend SHALL keep the earlier link and report the user as skipped in that run. WHEN the database change that adds this rule runs on a company database where one Account has several links, THE backend SHALL keep only that Account's most recent link (latest `linked_at`) and remove the others.
  - AC-001.80: THE Keycloak realm `tsolve-ops` SHALL also have the confidential client `grafana`, with the standard flow only, PKCE `S256`, the exact redirect URI `https://grafana.<base>/login/generic_oauth`, the `email` claim and `email_verified` in the token, and the second factor of AC-001.66 for every user (platform WP-11; platform Task 33; AC-001.66 is unchanged).
  - AC-001.81: THE backend SHALL publish the gauge `tsolve_active_users_24h` with the label `workspace` (the site name) for every Workspace of the catalog, equal to the number of that Workspace's Accounts whose last sign-in time is within the last 24 hours, refreshed once at start-up and then every `TENANT_METRICS_INTERVAL_MINUTES` minutes (default 15), and SHALL put no email, Account id or other UUID in any label (platform WP-11; platform AC-016.7).
  - AC-001.82: IF reading one Workspace's count for AC-001.81 fails, THEN THE backend SHALL leave out only that Workspace's gauge and log the site name and the gauge name, with no email or Account id (platform WP-11).
  - AC-001.83: WHEN another module asks `JiraAccountLinkLookup.trackerAccountId` for an Account, THE backend SHALL answer, in the Workspace bound by `TenantScope`, the ticket tracker account id that Account is linked to, whatever the Account's status, and nothing when the Account id is null, unknown or not linked.
  - AC-001.85: WHEN `platform-console` asks `WorkspaceAccountReader` for the sign-in activity of one Workspace since a given moment, THE backend SHALL answer the latest sign-in time of its Accounts (none when no Account has signed in) and the number of its Accounts whose last sign-in is at or after that moment, whatever their status, binding the Workspace itself and returning no name, email or Account id.
  - AC-001.86: IF the Workspace cannot be read for AC-001.85, THEN THE call SHALL throw an exception that carries no Account data.

### STORY-002: Log out
- As an Employee, I want to log out so that my session ends and the next person at this computer sees nothing of
  mine. (KAN-106)
- Acceptance:
  - AC-002.1: WHEN a signed-in user sends `POST /api/v1/auth/logout` with a valid CSRF token, on a Workspace site or on `admin.`, THE backend SHALL end the Redis session, expire the cookie `__Host-TSOLVE_SESSION` (`Max-Age=0`, with `Secure` and `Path=/` and no `Domain`) and answer 200 with `{ logoutUrl }`, the Keycloak end-session URL of the realm that signed the person in (`tsolve`, or `tsolve-ops` on `admin.`) carrying the kept `id_token_hint` and `post_logout_redirect_uri` set to `/login` on the same site (K10, Q7).
  - AC-002.2: WHEN a session has been ended by logout, THE backend SHALL answer every later request that carries its cookie with 401 and `code` `MSG07`.
  - AC-002.3: WHEN a Workspace session ends, THE backend SHALL publish exactly one `SessionEnded` event with the Account id, the Workspace id, the session id and the reason, after the session is gone. The reason SHALL be `LOGOUT` (AC-002.1), `EXPIRED` (AC-001.23) or `DEACTIVATED` (AC-001.27). The reason is also `DEACTIVATED` when the Account no longer exists. The reason is also `LOGOUT` when a new sign-in in the same browser ends a session that is still inside the limits of AC-001.23 (AC-001.18).
  - AC-002.4: WHILE a Workspace session is past a limit of AC-001.23 and no request uses it, THE backend SHALL still remove it from the shared session store and publish `SessionEnded` with `EXPIRED` at most 15 minutes after the limit passed.
  - AC-002.5: WHEN a user logs out, THE backend SHALL keep every Jira account link of the Account unchanged.
  - AC-002.6: IF `POST /api/v1/auth/logout` comes with no valid session, THEN THE backend SHALL answer 401 with `code` `MSG07` (be-foundation AC-002.4) and publish no event. The web app still clears its data and opens Login (fe-foundation AC-008.3).
  - AC-002.7: THE user menu SHALL be the one place to log out (fe-foundation AC-008.1 to AC-008.3); THE My Profile screen SHALL have no "Log out" button of its own.
  - AC-002.8: THE `logoutUrl` SHALL be built only from the session's own `id_token_hint` and the site of the request, never from a request parameter, and the web app SHALL navigate the browser to it so that Keycloak ends its own SSO session (K10, fe-foundation `useSignOut`, change request KAN-198).

### STORY-003: My profile with solution history
- As an Employee, I want to see my account and what I can reach, with a way to the Solutions I wrote, so that I
  know my Roles, Departments, Projects and Spaces and can follow what happened to my work. (KAN-160)
- Acceptance:
  - AC-003.1: WHEN a signed-in user opens My Profile (`/profile`), THE web app SHALL show, read-only and from the session (fe-foundation AC-001.2):
    - full name and email;
    - the Roles with the labels of fe-foundation AC-001.1 (Employee always);
    - the Departments in one row, a Project Manager's own Department first, each name once; the row is labelled "Department" when there is one;
    - the Projects, each with its Department and the user's role in it (the empty case is AC-003.16).
  - AC-003.2: WHERE the user is a Knowledge Manager, THE My Profile screen SHALL list "Spaces I manage" from the session's managed Spaces.
  - AC-003.3: WHEN My Profile opens, THE web app SHALL load `GET /api/v1/me/spaces` and list "Spaces I can view" by name (the loading and empty states are AC-003.15).
  - AC-003.4: WHEN a signed-in user calls `GET /api/v1/me/spaces`, THE backend SHALL answer 200 with a list of `SpaceRef` (`spaceId`, `name`), sorted by name, exactly as the viewable Space lookup returns them for the signed-in Account.
  - AC-003.5: WHILE the viewable Space lookup has no implementation (`wiki` not built), THE backend SHALL answer `GET /api/v1/me/spaces` with 200 and an empty list.
  - AC-003.7: THE backend SHALL call the viewable Space lookup only with the signed-in Account's id, in its own Workspace, and SHALL take no user id or Workspace from the request (GBR-37).
  - AC-003.10: IF nobody is signed in, THEN THE backend SHALL answer `GET /api/v1/me/spaces` with 401 and `code` `MSG07`. Every signed-in user (Employee) SHALL be allowed to call it.
  - AC-003.14: IF loading "Spaces I can view" fails, THEN THE My Profile screen SHALL show MSG06 in the Spaces card only and still show the account information of AC-003.1 and the other cards.
  - AC-003.15: THE My Profile screen SHALL always show the Spaces card, whatever the user's Roles:
    - WHILE "Spaces I can view" loads, the card shows a loading spinner at once, with no delay;
    - WHEN "Spaces I can view" has loaded and is empty, the card shows, under "Spaces I can view", the grey text MSG142 ("No Spaces found");
    - "Spaces I manage" shows only for a Knowledge Manager with managed Spaces (AC-003.2); when loading fails, AC-003.14 applies.
  - AC-003.16: THE My Profile screen SHALL always show the Projects card; WHEN the user has no Projects, it SHALL show, in place of the table, the grey text MSG143 ("Not a member of any Project.").
  - AC-003.25: WHERE the session's Roles include Ticket Resolver or Project Manager, THE My Profile screen SHALL show in the Account card a link "My Solutions" that opens the Solutions screen with the Mine filter on (`/solutions?mine=true`, search AC-001.17); otherwise it SHALL show no such link.

### STORY-004: View Workspace users (KAN-107 / UC-04)
- As an Admin, I want to search and filter the users of my Workspace so that I can manage their accounts.
- Acceptance:
  - AC-004.1: WHEN an Admin opens `/users`, THE frontend SHALL display a User List containing only accounts returned for the current Workspace.
  - AC-004.2: WHEN an Admin submits a search or changes role, status or Department filters, THE frontend SHALL request and display the matching users using URL-backed filter state.
  - AC-004.3: WHEN an Admin changes the page or sort order, THE frontend SHALL request the corresponding results with 20 rows per page by default and preserve that state in the URL.
  - AC-004.4: WHEN the users request is pending, THE frontend SHALL display the existing loading state.
  - AC-004.5: IF the users request fails, THEN THE frontend SHALL display the catalog error and a retry action.
  - AC-004.6: IF no users match the request, THEN THE frontend SHALL display MSG04.
  - AC-004.7: IF the signed-in user lacks the Admin role, THEN THE existing route guard SHALL prevent access to the User List and User Detail routes.
  - AC-004.8: IF an Admin submits a search longer than 100 characters after trimming, THEN THE frontend SHALL display MSG02 for Search with a limit of 100 characters, preserve the entered text and leave the current query, URL and displayed results unchanged.
- Acceptance, backend (KAN-107, 2026-11-07):
  - AC-004.9: WHEN a signed-in Admin requests `GET /api/v1/users`, THE backend SHALL return one `UserAccountPage` of the Accounts in the Workspace bound to the request, each with its UUID `id`, `fullName` (null when empty), `email`, `roles` (EMPLOYEE plus the Account's `user_role` rows, in the `Role` enum order), `department` (`DepartmentRef` with the Department's UUID public id and name, or null), `status` and `lastSignInAt` (or null).
  - AC-004.10: WHEN `q`, `role`, `status` or `departmentId` is given, THE backend SHALL return only the Accounts matching all of them: `q` trimmed as a case-insensitive substring of the full name or the email, with `%`, `_` and `\` matched literally; `role=EMPLOYEE` as Accounts with no `user_role` row, any other `role` as Accounts holding it; `status` as equal; `departmentId` as the Department's UUID public id; an empty `q` as no search.
  - AC-004.11: WHEN `sort` names `fullName`, `email` or `lastSignInAt` with `asc` or `desc`, THE backend SHALL order by that field ignoring case, with a missing value ordered as an empty value (first ascending, last descending) and the Account `id` as the final tie-breaker; WHEN `sort` is absent or names another field, THE backend SHALL order by `fullName,asc`.
  - AC-004.12: THE backend SHALL page the result with `page` from 0 (default 0) and `size` default 20, a `size` above 100 read as 100, and SHALL report `size`, `number`, `totalElements` and `totalPages` of the filtered result; a page past the end SHALL return empty `content` with the same totals.
  - AC-004.13: IF `q` is longer than 100 characters after trimming, THEN THE backend SHALL answer 400 MSG02 with parameters `field_name: Search` and `max_length: 100` and read no Account; IF `role`, `status` or `departmentId` is not a valid value, THEN THE backend SHALL answer 400 and read no Account.
  - AC-004.14: WHEN a signed-in Admin requests `GET /api/v1/users/departments`, THE backend SHALL return the bound Workspace's Active Departments as `DepartmentRef` records (UUID public id, name), ordered by name ignoring case.
  - AC-004.15: IF a request to `GET /api/v1/users` or `GET /api/v1/users/departments` is not signed in, THEN THE backend SHALL answer 401 MSG07; IF the signed-in user lacks the Admin role, THEN THE backend SHALL answer 403 MSG08; in both cases it SHALL read no Account or Department.
  - AC-004.16: THE backend SHALL read the Accounts, Roles and Departments of AC-004.9 to AC-004.14 only inside the Workspace bound by `TenantScope`, in that Workspace's own database, so an Account of another Workspace is never returned or counted; IF no Workspace is bound, THEN THE backend SHALL answer 500 MSG06 and return no row.
  - AC-004.17: WHILE the `identity-mock` profile is active (interim, until the Workspace session of Tasks 26a and 26b, KAN-275, signs requests in), THE backend SHALL sign each `/api/**` request that has no authentication yet in as the configured mock Account bound to the configured Workspace, re-reading the Account and its Roles on every request, and SHALL leave the request signed out IF that Account does not exist or is Deactivated; WHILE the profile is not active, THE backend SHALL sign no request in this way.
  - AC-004.18: WHEN the backend starts with the `identity-mock` profile, THE backend SHALL ensure, in the configured Workspace's database, the mock Admin Account, two Active Departments and at least six demo Accounts with mixed Roles, Departments and statuses, adding only the rows that are missing; WHILE the profile is not active, THE backend SHALL seed no such row.

### STORY-005: Add a user account (KAN-108 / UC-05)
- As an Admin, I want to add an account using a company email so that an employee the Jira synchronisation cannot add can still sign in (fallback, decision ID12).
- Acceptance:
  - AC-005.1: WHEN an Admin chooses to add a user, THE frontend SHALL open the creation mode of User Detail at `/users/new`.
  - AC-005.2: WHEN an Admin submits a new account, THE frontend SHALL validate required inputs, email format and the SRS email limit of 100 characters using catalog messages.
  - AC-005.3: IF an email is outside the Workspace domain or already belongs to an account, THEN THE mock API SHALL reject creation and THE frontend SHALL display the corresponding catalog validation message without losing form input.
  - AC-005.4: WHEN a new account is created, THE mock API SHALL include the Employee role and THE frontend SHALL prevent removing that baseline role; THE creation mode SHALL offer only the Admin and Knowledge Manager Roles besides Employee (decision ID4).
  - AC-005.5: THE creation mode SHALL offer the Department as optional and SHALL not offer the Project Manager or Ticket Resolver Role, which come from Jira project roles (decisions ID4, ID12).
  - AC-005.6: WHEN an Admin assigns Knowledge Manager Spaces, THE frontend SHALL use API-provided options and THE mock API SHALL allow up to three Knowledge Managers per Space, returning MSG117 when a requested Space already has three.
  - AC-005.7: WHEN creation succeeds, THE frontend SHALL invalidate affected user queries and display the catalog success feedback.
  - AC-005.8: IF the email belongs to a Deactivated account, THEN THE mock API SHALL reject duplicate creation with MSG111 so the Admin can reactivate the existing account.
- Acceptance, backend (KAN-108, 2026-11-07):
  - AC-005.9: WHEN a signed-in Admin sends a valid `POST /api/v1/users`, THE backend SHALL create, in the bound Workspace's database and in one transaction, an Active Account with source T_SOLVE, the trimmed lower-cased email, no full name and no sign-in time, its `user_role` rows for the requested Roles other than EMPLOYEE, its Department (or none) and its managed Spaces, and SHALL answer 201 with the `UserAccount` (EMPLOYEE always included).
  - AC-005.10: IF the email is missing or blank, THEN THE backend SHALL answer 400 MSG01 (`field_name: Email`, field `email`); IF it is longer than 100 characters, THEN 400 MSG02 (`field_name: Email`, `max_length: 100`); IF it is not a valid email or its domain is not the Workspace's company domain (ignoring case), THEN 400 MSG03 (field `email`); in each case THE backend SHALL create nothing.
  - AC-005.11: IF an Account with that email already exists in the bound Workspace, THEN THE backend SHALL answer 409 with MSG11 (field `email`) for an Active Account or MSG111 for a Deactivated one, and SHALL create nothing.
  - AC-005.12: IF `roles` is missing, holds a value that is not a Role, or holds PROJECT_MANAGER or TICKET_RESOLVER, THEN THE backend SHALL answer 400 MSG01 (`field_name: Roles`, field `roles`); IF `departmentId` is present and names no Active Department of the Workspace, THEN 400 MSG01 (`field_name: Department`, field `departmentId`); in each case THE backend SHALL create nothing (decision ID12).
  - AC-005.13: IF `spaceIds` names a Space that is not an Active Space of the Workspace, or the Roles include KNOWLEDGE_MANAGER with no Space, or Spaces are given without KNOWLEDGE_MANAGER, THEN THE backend SHALL answer 400 MSG01 (`field_name: Spaces`, field `spaceIds`); IF a requested Space already has three Knowledge Managers (`space_manager` rows), THEN 409 MSG117 with `space_name` (field `spaceIds`); in each case THE backend SHALL create nothing, and two creations racing for the last free place of a Space SHALL never leave it with more than three.
  - AC-005.14: WHEN a signed-in Admin requests `GET /api/v1/users/creation-options`, THE backend SHALL return the Workspace's company domain and its Active Spaces as `SpaceRef` (UUID public id, name), Spaces that already have Knowledge Managers included, ordered by name ignoring case.
  - AC-005.15: THE backend SHALL take the company domain from `WorkspaceLookup` for the bound Workspace; WHILE the `identity-mock` profile is active and the lookup gives no domain, THE backend SHALL use `tsolve.identity.mock.company-domain`; IF there is still no domain, THEN THE backend SHALL answer 500 MSG06 and create nothing.
  - AC-005.16: WHEN an Account is created, THE backend SHALL claim its email through the `WorkspaceEmailRegistry` port before saving, and SHALL keep the claim IF saving fails, so the email stays reserved for that Workspace and a second try there succeeds; IF the registry refuses the email, THEN THE backend SHALL answer 409 MSG155 (field `email`) and create nothing.
  - AC-005.17: IF a creation or creation-options request is not signed in, THEN THE backend SHALL answer 401 MSG07; IF the caller lacks the Admin role, THEN 403 MSG08; WHEN an Account is created, THE backend SHALL record one audit event (`ROLE_CHANGE`, target the new Account, details: Roles, Department, Spaces) through `AuditService`.
  - AC-005.18: WHEN the web process starts with the Registry configured and the profile not `dev`, THE backend SHALL claim for each Workspace, Active and Suspended, oldest first, the email of every one of its Accounts, Deactivated included, before it accepts requests; a second run with no new Account SHALL change nothing.
  - AC-005.19: IF the email of an Account is already recorded for another Workspace during that run, THEN THE backend SHALL keep that claim (no claim is moved), log the id of the Workspace and of the Account that were refused and never the email, and go on starting.
  - AC-005.20: IF the Accounts of one Workspace cannot be read or claimed during that run, THEN THE backend SHALL log an error with its Workspace id, go on with the other Workspaces and start; the next start SHALL claim the emails that are still missing; IF the Workspaces themselves cannot be listed, THEN the start SHALL fail.

### STORY-006: Change account status (KAN-109 / UC-06)
- As an Admin, I want to deactivate departed employees while retaining their account history.
- Acceptance:
  - AC-006.1: WHEN an Admin activates a Deactivated account, THE frontend SHALL submit the change and refresh its detail and affected list queries after success.
  - AC-006.2: WHEN an Admin deactivates an account that is the only Active Project Manager of no `ACTIVE` Project and has no Space requiring handover (AC-006.14), THE frontend SHALL request confirmation using MSG57 before submitting the change.
  - AC-006.3: IF the target is the last Active Admin, THEN THE mock API SHALL reject deactivation and THE frontend SHALL display MSG56.
  - AC-006.4: IF the target is the current Admin, THEN THE frontend SHALL disable self-deactivation with MSG112.
  - AC-006.5: WHEN a Knowledge Manager who is the only Active Knowledge Manager (no other Active Account holding KNOWLEDGE_MANAGER has a `space_manager` row for it) of at least one Space is deactivated, THE frontend SHALL open Hand Over Responsibilities with MSG_NEW_2 and require an eligible recipient for every such Space before completion; Spaces that keep another Active Knowledge Manager need no handover, and no Project is handed over in T-Solve (decisions ID2, ID19).
  - AC-006.6: IF no eligible replacement exists for an affected Space, THEN THE frontend SHALL block completion and display MSG118; IF the Account is the only Active Project Manager of at least one `ACTIVE` Project (the `projects` of AC-007.9), THEN THE frontend SHALL block the deactivation before any handover and display `MSG_NEW_IDENTITY_2` naming those Projects (decision ID19).
  - AC-006.7: WHEN deactivation succeeds, THE mock API SHALL retain the account and its responsibility/history references rather than delete the user.
  - AC-006.8: IF a status update fails or is cancelled, THEN THE frontend SHALL retain the last confirmed status and allow retry without reporting success.
- Acceptance, backend (KAN-109, 2026-11-10). Sources: `PUT /api/v1/users/{userId}/status` in `tsolve-api.yaml` and the MSW mock (`status-handlers.ts`, `handover.ts`); the eligibility of AC-007.9 and the handover writes of AC-007.19 (KAN-110). A Deactivated Account is refused at sign-in and loses its session under AC-001.13 and AC-001.27, which this change does not alter.
  - AC-006.9: WHEN a signed-in Admin sends a valid `PUT /api/v1/users/{userId}/status` with `status` `DEACTIVATED`, THE backend SHALL, in one transaction in the bound Workspace's database, set the Account's status to `DEACTIVATED`, apply the handovers of AC-006.15, keep the Account, its `user_role` rows, its Department and its other `project_membership` rows (never deleting the Account or its history), and answer 200 with the updated `UserDetail` of AC-007.8.
  - AC-006.10: WHEN a signed-in Admin sends a valid `PUT /api/v1/users/{userId}/status` with `status` `ACTIVE`, THE backend SHALL set the Account's status to `ACTIVE`, keep its Roles, Department and memberships, give back no Project or Space handed over earlier, and answer 200 with the updated `UserDetail`.
  - AC-006.11: IF the request is not signed in, THEN THE backend SHALL answer 401 MSG07; IF the caller lacks the Admin role, THEN 403 MSG08; IF `userId` is not a UUID or names no Account of the bound Workspace, THEN 404 MSG04; in each case it SHALL change nothing.
  - AC-006.12: IF the body is not a JSON object, `status` is missing or is neither `ACTIVE` nor `DEACTIVATED`, `projectHandovers` / `spaceHandovers` is present and not a list of `{projectId | spaceId, recipientId}` strings, or `status` is `ACTIVE` and either list is not empty, THEN THE backend SHALL answer 400 MSG06 and change nothing.
  - AC-006.13: IF the request deactivates the Workspace's only Active Admin, THEN THE backend SHALL answer 409 MSG56; otherwise, IF it deactivates the caller's own Account, THEN 409 MSG112; in both cases it SHALL change nothing, also when two Admins deactivate each other, or one deactivates while another removes an Admin Role under AC-007.15, at the same time (status and role updates are serialized and the Admin rows are locked in the transaction).
  - AC-006.14: WHEN `status` is `DEACTIVATED`, IF the Account is the only Active Project Manager (AC-015.2) of at least one `ACTIVE` Project, THEN THE backend SHALL answer 409 `MSG_NEW_IDENTITY_2` with `project_names` (those Projects' Jira project keys, ordered by name ignoring case, comma-separated) (decision ID19); otherwise it SHALL treat as affected every Space the Account manages of which it is the only Active Knowledge Manager (no other Active Account holding KNOWLEDGE_MANAGER has a `space_manager` row for it); IF an affected Space has no eligible recipient under AC-007.9 at submission, THEN 409 MSG118; IF `spaceHandovers` does not name each affected Space exactly once with a currently eligible recipient, names anything else, or `projectHandovers` is not empty, THEN 400 MSG01 (`field_name: Hand Over Responsibilities`); in each case it SHALL change nothing. The Project Manager check SHALL be decided with the Project's `project_membership` rows locked, so a synchronisation run removing another Project Manager at the same time never leaves an `ACTIVE` Project without an Active Project Manager because of this deactivation; affected Spaces SHALL be decided with the Space rows locked, so two Knowledge Managers of one Space removed at the same time never leave it without an Active Knowledge Manager.
  - AC-006.15: WHEN a deactivation is applied, THE backend SHALL give each Space recipient that Space, remove the Account's `space_manager` rows of every Space it managed, and keep the Account's `project_membership` rows, which the Jira synchronisation alone changes (decision ID2); a Deactivated Account counts as no Project Manager and no Resolver (AC-015.2).
  - AC-006.16: THE backend SHALL check, in this order, AC-006.11, AC-006.12, then for a deactivation AC-006.13 and AC-006.14, answer with the first failure, and commit nothing unless all pass; a database failure after the first write SHALL roll back the whole change. WHEN the Account already has the requested status and no handover is due, THE backend SHALL answer 200 with its `UserDetail` and change nothing.
  - AC-006.17: WHEN a request changes the status or applies a handover, THE backend SHALL record one `ROLE_CHANGE` audit event through `AuditService` (target the Account; details: the status before and after, and the Project and Space handovers with their recipients), which is the only kept history of the former manager; a request that changes nothing SHALL record no event.
  - AC-006.18: THE backend SHALL read and write the rows of AC-006.9 to AC-006.17 only in the Workspace bound by `TenantScope`, so a recipient, Project or Space of another Workspace is never accepted; IF no Workspace is bound, THEN 500 MSG06.
  - AC-006.19: WHEN the backend starts with the `identity-mock` profile, THE backend SHALL ensure in the configured Workspace's database a second Active Knowledge Manager who manages no Space, so the seeded Knowledge Manager can be deactivated with a Space handover, adding only the missing rows.

### STORY-007: Update roles, Department and Spaces (KAN-110 / UC-07)
- As an Admin, I want to update a user's roles and assignments so that their responsibilities match their work.
- Acceptance:
  - AC-007.1: WHEN an Admin opens an existing User Detail, THE frontend SHALL load the selected user's roles, status, Department and managed Spaces from the API.
  - AC-007.2: WHEN an Admin saves role and assignment changes, THE mock API SHALL retain Employee, accept changes only to Admin, Knowledge Manager and managed Spaces, and allow up to three Knowledge Managers per Space (MSG117 beyond that).
  - AC-007.3: WHEN a role or assignment change removes managed responsibilities, THE frontend SHALL require the existing D3 handover flow before submitting the completed change.
  - AC-007.4: IF an Admin attempts to remove their own Admin role, THEN THE frontend SHALL disable that action with MSG113.
  - AC-007.6: WHEN a role update succeeds, THE frontend SHALL invalidate affected list, detail and session queries so subsequent mock requests use the updated permissions.
  - AC-007.7: IF updating roles or assignments fails, THEN THE frontend SHALL preserve the unsaved form and display the API's catalog error without committing partial changes.
- Acceptance, backend (KAN-110, 2026-11-07):
  - AC-007.8: WHEN a signed-in Admin requests `GET /api/v1/users/{userId}` for an Account of the bound Workspace, THE backend SHALL return its `UserDetail`: the `UserAccount` fields of AC-004.9; `isCurrentUser` (true when the Account is the caller); `ticketResolverProjectIds` (the Projects where the Account is a `MEMBER`, only WHILE it holds TICKET_RESOLVER, else empty); `projects` (each Project with a `project_membership` row of the Account and a Project Manager, as `UserProject` with the Project's UUID public id, its Jira project key as `name`, its `DepartmentRef`, `isActive` = status `ACTIVE`, and its Project Manager's id; a Project without a Project Manager is left out); `managedSpaces` (the Spaces it manages, as `SpaceRef`).
  - AC-007.9: WHEN a signed-in Admin requests `GET /api/v1/users/{userId}/handover-options`, THE backend SHALL return one `projects` entry per `ACTIVE` Project of which the Account is the only Active Project Manager (AC-015.2), each with an empty `recipients` list (the Project Manager is changed in Jira, decision ID19), and one `spaces` entry per Space the Account manages of which it is the only Active Knowledge Manager (no other Active Account holding KNOWLEDGE_MANAGER has a `space_manager` row for it), whose `recipients` are the other Active Accounts holding KNOWLEDGE_MANAGER; entries and recipients ordered by name ignoring case.
  - AC-007.10: WHEN a signed-in Admin sends a valid `PUT /api/v1/users/{userId}`, THE backend SHALL, in one transaction in the bound Workspace's database, set the Account's ADMIN and KNOWLEDGE_MANAGER `user_role` rows to the requested ones, keep its PROJECT_MANAGER and TICKET_RESOLVER Roles as the Jira synchronisation set them, keep its Department WHILE its source is JIRA and set it to `departmentId` (or none) WHILE its source is T_SOLVE, set its managed Spaces to `spaceIds`, apply the Space handovers of AC-007.19, and answer 200 with the updated `UserDetail` (EMPLOYEE always included).
  - AC-007.11: IF a request to `GET /api/v1/users/{userId}`, its `handover-options` or `PUT /api/v1/users/{userId}` is not signed in, THEN THE backend SHALL answer 401 MSG07; IF the caller lacks the Admin role, THEN 403 MSG08; IF `userId` is not a UUID or names no Account of the bound Workspace, THEN 404 MSG04; in each case it SHALL change nothing.
  - AC-007.12: IF the `PUT` body is not a JSON object, THEN THE backend SHALL answer 400 MSG06 and change nothing; IF `projectHandovers` / `spaceHandovers` is present and not a list of `{projectId | spaceId, recipientId}` strings, THEN THE backend SHALL answer 400 MSG06 and change nothing, checked after AC-007.15 and before AC-007.16, as the MSW mock does.
  - AC-007.13: IF `roles` is missing or holds a value that is not a Role, THEN THE backend SHALL answer 400 MSG01 (`field_name: Roles`, field `roles`); IF `roles` adds or drops PROJECT_MANAGER or TICKET_RESOLVER against the Account's current Roles, THEN 400 MSG01 (`field_name: Roles`, field `roles`); IF the Account's source is JIRA and `departmentId` is present and differs from its current Department, or its source is T_SOLVE and `departmentId` names no Active Department of the Workspace, THEN 400 MSG01 (`field_name: Department`, field `departmentId`); in each case it SHALL change nothing (decisions ID4, ID5, ID12).
  - AC-007.14: IF `spaceIds` names a Space of no Workspace Space, names a HIDDEN Space the Account does not already manage, repeats a Space, is empty while the Roles include KNOWLEDGE_MANAGER, or is not empty while they do not, THEN THE backend SHALL answer 400 MSG01 (`field_name: Spaces`, field `spaceIds`); IF a requested Space the Account does not already manage already has three Knowledge Managers, THEN 409 MSG117 with `space_name` (field `spaceIds`), also when two updates race for its last free place; in each case it SHALL change nothing.
  - AC-007.15: IF the request removes ADMIN from the Workspace's only Active Admin, THEN THE backend SHALL answer 409 MSG56; otherwise, IF it removes ADMIN from the caller's own Account, THEN 409 MSG113; in both cases it SHALL change nothing, also when two Admins remove each other's Admin role at the same time (the Admin rows are locked in the transaction).
  - AC-007.16: THE backend SHALL treat as affected every Space the Account manages that is not in `spaceIds` and of which it is the only Active Knowledge Manager (no other Active Account holding KNOWLEDGE_MANAGER has a `space_manager` row for it); affected Spaces SHALL be decided with the Space rows locked, as in AC-006.14.
  - AC-007.17: IF an affected Space has no eligible recipient under AC-007.9 at submission, THEN THE backend SHALL answer 409 MSG118; IF `spaceHandovers` does not name each affected Space exactly once with a currently eligible recipient, names anything else, or `projectHandovers` is not empty, THEN 400 MSG01 (`field_name: Hand Over Responsibilities`); in each case it SHALL change nothing.
  - AC-007.19: WHEN the update is applied, THE backend SHALL give each Space recipient that Space, remove the Account's `space_manager` rows of the Spaces not in `spaceIds`, and change no `project_membership` row, which the Jira synchronisation alone changes (decision ID2).
  - AC-007.20: THE backend SHALL check, in this order, AC-007.11, the JSON-object check of AC-007.12, AC-007.13, AC-007.14, AC-007.15, the handover shape checks of AC-007.12, then AC-007.16 and AC-007.17, answer with the first failure, and commit nothing unless all pass; a database failure after the first write SHALL roll back the whole update.
  - AC-007.21: WHEN an update is applied, THE backend SHALL record one `ROLE_CHANGE` audit event through `AuditService` (target the Account; details: Roles, Department and Spaces before and after, the Project and Space handovers with their recipients, and the removed memberships), which is the only kept history of former managers and memberships.
  - AC-007.22: THE backend SHALL read and write the rows of AC-007.8 to AC-007.21 only in the Workspace bound by `TenantScope`, so a recipient, Project or Space of another Workspace is never offered or accepted; IF no Workspace is bound, THEN 500 MSG06.
  - AC-007.23: WHEN the backend starts with the `identity-mock` profile, THE backend SHALL ensure in the configured Workspace's database at least two Active Projects and one non-Active Project of a demo Department managed by a seeded Project Manager, a second eligible Project Manager for one of them only, and `MEMBER` rows for a seeded Ticket Resolver, adding only the missing rows.

### STORY-009: Hand over Spaces (KAN-112 / Jira UC-09)
- As an Admin, I want to transfer every Space managed by a departing or reassigned Knowledge Manager to eligible replacements before completing the including account change.
- Sources: Jira KAN-112 inspected on 2026-10-31 (all Spaces before deactivation or role removal; called from UC-06 and UC-07); existing AC-006.5–006.8, AC-007.2–007.3 and AC-007.6–007.7. Delivery decision: frontend, mutable MSW and OpenAPI proposal, with backend integration deferred.
- Acceptance:
  - AC-009.1: WHEN an Admin deactivates a Knowledge Manager through KAN-109 / UC-06, THE frontend SHALL open the existing Hand Over Responsibilities popup and require a recipient for every Space of which that user is the only Active Knowledge Manager (no other Active Account holding KNOWLEDGE_MANAGER has a `space_manager` row for it) before submitting deactivation; Spaces that keep another Active Knowledge Manager SHALL not be listed.
  - AC-009.2: WHEN an Admin removes Knowledge Manager or removes managed Spaces through KAN-110 / UC-07, THE frontend SHALL require handover of every removed Space of which the user is the only Active Knowledge Manager (no other Active Account holding KNOWLEDGE_MANAGER has a `space_manager` row for it) before submitting that change, SHALL list no removed Space that keeps another Active Knowledge Manager, and SHALL retain the selected Spaces that remain assigned to the user.
  - AC-009.3: WHEN Space recipients are loaded, THE frontend and mock API SHALL offer only other Active Knowledge Managers in the current Workspace, without a Department restriction, excluding the outgoing manager.
  - AC-009.4: WHEN the including change is submitted, THE mock API SHALL revalidate current eligibility and require exactly one eligible recipient for each affected Space, rejecting missing, duplicate, unrelated or ineligible assignments without changing any account or responsibility data.
  - AC-009.5: IF any affected Space has no eligible recipient, THEN THE frontend SHALL display MSG118 and prevent completion, and THE mock API SHALL reject the including change without changing account or responsibility data.
  - AC-009.6: IF the Admin cancels or the including mutation fails, THEN THE frontend and mock API SHALL retain the last confirmed account and responsibility data; a failed mutation SHALL show its catalog error and keep entered handover choices available for retry.
  - AC-009.7: WHEN the including mutation succeeds, THE mock API SHALL transfer every affected Space exactly once, retain Space ids and former-manager history, and commit the account change and any accompanying Project handovers together; THE frontend SHALL invalidate affected user and session queries using the existing hooks.
  - AC-009.8: WHILE recipient lookup is pending, refreshing or failed, THE frontend SHALL prevent submission and show the existing loading or error-with-retry state; WHILE the including mutation is pending, THE frontend SHALL prevent duplicate submission.
  - AC-009.9: WHEN a former manager is reactivated or their Knowledge Manager role is restored, THE mock API SHALL retain confirmed Space handovers rather than return those Spaces automatically.

### STORY-010: The first Admin Account of a new Workspace (`FirstAdminCreator`; platform STORY-013)
- As the T-Solve operations team, we want the `platform` provisioning service to ask `identity` for the first Admin
  Account of a new Workspace, so that every Workspace starts with one Active Admin who can sign in with Google.
- Sources: platform `spec.md` AC-013.1 (step 5), AC-013.13…AC-013.19 and Interface Contracts (`FirstAdminCreator`,
  `InvitationJobQueue`); decisions of 4/11 (KAN-98 Q1…Q5: the port is declared by `platform` and implemented here; the
  first Admin is Active and invited by email; the invitation is outside the all-or-nothing rule); GBR-16, GBR-37, D7.
- Acceptance:
  - AC-010.1: WHEN `platform` calls `createFirstAdmin(workspaceId, email)` inside `TenantContext.runIn(workspaceId)` (platform AC-013.14), THE identity module SHALL create in the bound Workspace's own database one Account with the email in lower case, status `ACTIVE`, an empty full name and no sign-in time, and the Role Admin (Employee is implied, be-foundation AC-002.2), and SHALL return the Account's `UUID` and nothing else.
  - AC-010.2: THE identity module SHALL write the Account and its Role row in one transaction, so that either both exist or neither does (platform AC-013.16).
  - AC-010.3: IF no Workspace is bound, or the bound Workspace is not `workspaceId`, THEN THE identity module SHALL throw an exception and create nothing (platform AC-013.14: the call runs only inside the Workspace's own `runIn`).
  - AC-010.4: IF the email is null, blank or not a valid email address, THEN THE identity module SHALL throw a `BusinessRuleException` with the field `email` and create nothing (a second check behind platform AC-013.4).
  - AC-010.5: IF the Workspace's database already has an Account with that email (compared in lower case), THEN THE identity module SHALL throw a `BusinessRuleException` with the field `email` and create nothing, and THE exception SHALL reach the provisioning service unchanged so that it undoes the creation (platform AC-013.16).
  - AC-010.6: THE identity module SHALL NOT call `WorkspaceCatalog.claimEmail` from `createFirstAdmin`, because the email is claimed for the new Workspace at step 4 of platform AC-013.1, before the call, and a lost race ends there (platform AC-013.19).
  - AC-010.7: THE identity module SHALL create no password, token, link or other credential for the first Admin, and SHALL log neither the email nor the Account's name: the Admin signs in with Google under AC-001.11 to AC-001.13 like any Account, and the invitation email and its job belong to `platform` and `worker` (platform AC-013.17, AC-013.18).
  - AC-010.8: THE identity module SHALL offer `createFirstAdmin` as a Spring bean implementing the `platform` port `FirstAdminCreator` in every profile that serves a Workspace creation (`ops` and the one that serves the Platform Console), so that the backend does not refuse to start (platform AC-013.15).
  - AC-010.9: WHEN `platform` calls `FirstAdminCreator.hasSignedIn(workspaceId, accountId)` inside `TenantContext.runIn(workspaceId)`, THE identity module SHALL return true exactly WHEN that Account's first sign-in time is set, whatever the Workspace's status and the Account's status (a deactivated Account that never signed in gives false), and SHALL change nothing and log no email (platform WP-11; platform AC-013.27 to AC-013.29).
  - AC-010.10: IF no Workspace is bound, the bound Workspace is not `workspaceId`, or the Workspace has no Account with that id, THEN THE identity module SHALL throw an exception and answer neither true nor false (platform WP-11).
  - AC-010.11: WHEN `platform` calls `AccountEmailLookup.emailOf(workspaceId, accountId)` inside `TenantContext.runIn(workspaceId)`, THE identity module SHALL return the email address of that Account in the bound Workspace, whatever the Account's status; IF no Workspace is bound, the bound Workspace is not `workspaceId`, or the Workspace has no Account with that id, THEN it SHALL throw an exception that carries no email, name or other Account data; the lookup SHALL change nothing, SHALL log no email, and SHALL be used only by `platform`'s first-Admin invitation job (platform AC-013.17).

### STORY-011: Shared Department, Project and Space scope checks (KAN-118 / E05 Authorization)
- As a developer of any T-Solve module, I want one identity service that says whether an Account may act in a
  Department, a Project or a Space, so that every module applies the same scope rules of the Permission Matrix.
- Sources: Jira KAN-118 ("helpers `canAccessDepartment / canAccessProject / canAccessSpace` shared by every package";
  "a Ticket Resolver belongs to the Departments of the Projects they are a member of"); Report3 v3460 §4.4 Permission
  Matrix footnotes ¹, ², ⁴, ⁸; GBR-16, GBR-17, GBR-20, GBR-28, GBR-30. User decisions of 10/11 (Q1–Q4, all
  recommendations): a port in `identity`, called from code and not from `@PreAuthorize`; the rules below, with no
  implicit access for Admin or Employee; only the helpers now, the existing per-module ports are not migrated; a
  refusal is 403 MSG08, also for an unknown id.
- Terms: the Account's *Projects as Project Manager* are its `project_membership` rows with `PROJECT_MANAGER`, counted
  only WHILE it holds the Role PROJECT_MANAGER; its *Projects as Ticket Resolver* are its `MEMBER` rows, counted only
  WHILE it holds TICKET_RESOLVER (as AC-007.8); its *Projects* are both; a Project counts whether it is `ACTIVE` or
  `REMOVED`. Every id is the public UUID (`department.public_id`, `project.public_id`, `space.public_id`).
- Acceptance:
  - AC-011.1: THE identity module SHALL offer every module the Spring bean `ScopeAccessService` (interface in `vn.tsolve.identity.service`) with `boolean canAccessDepartment(UUID accountId, UUID departmentId)`, `boolean canAccessProject(UUID accountId, UUID projectId)` and `boolean canAccessSpace(UUID accountId, UUID spaceId)`, and the matching `requireDepartment`, `requireProject` and `requireSpace`, which return nothing when the check is true.
  - AC-011.2: WHEN `canAccessDepartment` is called, THE service SHALL return true only WHEN the Department is the Account's own Department (`app_user.department_id`) WHILE the Account holds PROJECT_MANAGER, or the Department of one of its Projects.
  - AC-011.3: WHEN an Account holding TICKET_RESOLVER is a `MEMBER` of Projects of several Departments, THE service SHALL return true from `canAccessDepartment` for each of those Departments and false for every other Department (GBR-16, footnote ⁴).
  - AC-011.4: WHEN `canAccessProject` is called, THE service SHALL return true only WHEN the Project is one of the Account's Projects.
  - AC-011.5: WHEN `canAccessSpace` is called, THE service SHALL return true only WHEN the Account manages the Space (`space_manager`) WHILE it holds KNOWLEDGE_MANAGER, or the Space's Department is one for which `canAccessDepartment` is true (GBR-30: a Project Manager's own Department, a Ticket Resolver's Departments of their Projects).
  - AC-011.6: THE service SHALL grant nothing for the Roles ADMIN and EMPLOYEE alone: an Account whose only Roles are ADMIN and EMPLOYEE gets false from the three checks (the Admin's Department administration is guarded by its Role on the endpoint, not here).
  - AC-011.7: IF the Account is not `ACTIVE`, the Department is not `ACTIVE` (deleted, GBR-17), the Project's or Space's Department is not `ACTIVE`, or the Space is `HIDDEN`, THEN THE service SHALL return false.
  - AC-011.8: IF an argument is null or names no Account, Department, Project or Space of the bound Workspace, THEN THE service SHALL return false and not throw.
  - AC-011.9: THE service SHALL read only the database of the Workspace bound by `TenantScope`, so an Account, Department, Project or Space of another Workspace is never found; IF no Workspace is bound, THEN it SHALL throw the exception `TenantScope` throws (rendered 500 MSG06) and return no answer.
  - AC-011.10: IF a `require…` check is false, THEN THE service SHALL throw `ScopeAccessDeniedException` (in `vn.tsolve.identity.exception`, extending `MessageCodeException`), rendered 403 with `code` MSG08, the same for an unknown id as for a refused one.
  - AC-011.11: THE service SHALL only read: it SHALL change no row, record no audit event and log no Account, Department, Project or Space id.

### STORY-012: Map Jira project roles, groups and project categories (brief story 73)
- As an Admin, I want to map Jira project roles to Project roles, Jira groups to Departments and Jira project
  categories to Departments, so that people and Projects land in the right place.
- Sources: brief stories 73, 74; decisions ID2, ID3, ID5, ID14, ID16, ID18. A Jira project role is identified by its
  id, which is the same in every Jira project of the site; a group by its group id; a category by its id.
- Acceptance:
  - AC-012.1: WHEN a signed-in Admin requests `GET /api/v1/identity/jira-mapping`, THE backend SHALL answer 200 with the stored mapping of the bound Workspace: `projectRoles` (Jira project role id and name, and `PROJECT_MANAGER` or `RESOLVER`), `groups` (Jira group id and name, and a `DepartmentRef`) and `categories` (Jira project category id and name, and a `DepartmentRef`), each list ordered by the Jira name ignoring case.
  - AC-012.2: WHEN a signed-in Admin requests `GET /api/v1/identity/jira-mapping/options`, THE backend SHALL read with the Workspace's Jira App token (workspace `JiraServiceAccount`) the site's project roles, groups and project categories, and answer 200 with them (id and name, and for a project role the project key of AC-012.11, ordered by name ignoring case, without the role `atlassian-addons-project-access`) and the Workspace's Active Departments as `DepartmentRef`.
  - AC-012.3: IF there is no Jira App token for the Workspace, or Jira answers an error or does not answer within 10 seconds, THEN THE backend SHALL answer 503 with `code` `MSG06` to AC-012.2, log the Jira status code only and change nothing.
  - AC-012.4: WHEN a signed-in Admin sends a valid `PUT /api/v1/identity/jira-mapping` with the three lists, THE backend SHALL replace the stored mapping of the bound Workspace in one transaction and answer 200 with the stored mapping in the form of AC-012.1; the new mapping SHALL apply from the next synchronisation run (STORY-013).
  - AC-012.5: IF the body is not a JSON object with the three lists, a list names one Jira project role, group or category twice, a role maps to a value other than `PROJECT_MANAGER` or `RESOLVER`, or a Department is not an Active Department of the bound Workspace, THEN THE backend SHALL answer 400 MSG01 (`field_name: Jira mapping`) and change nothing.
  - AC-012.6: IF a request of AC-012.1, AC-012.2 or AC-012.4 is not signed in, THEN THE backend SHALL answer 401 MSG07; IF the caller lacks the Admin role, THEN 403 MSG08; in both cases it SHALL read no mapping, call no Jira API and change nothing.
  - AC-012.7: WHEN a `PUT` changes the stored mapping, THE backend SHALL record one `ROLE_CHANGE` audit event through `AuditService` (target the Jira mapping; details: the three lists before and after); a `PUT` that changes nothing SHALL record no event (decision ID16).
  - AC-012.8: WHILE a mapped Department is not Active, THE synchronisation SHALL treat the mapping rows that name it as absent.
  - AC-012.9: WHEN an Admin opens "Jira mapping" (`/users/jira-mapping`, a tab of the User List area, Admin only like AC-004.7), THE web app SHALL show three sections, "Jira project roles" (a Project role selector per role: Project Manager, Resolver or not mapped), "Jira groups" and "Jira project categories" (a Department selector per group or category, or not mapped), filled from AC-012.1 and AC-012.2, with a Save button that sends AC-012.4 and shows MSG05 on success.
  - AC-012.10: IF loading the options of AC-012.2 fails, THEN THE web app SHALL show the stored mapping read-only with the catalog error and a retry action and no Save button; IF saving fails, THEN it SHALL keep the unsaved choices and show the API's catalog error.
  - AC-012.11: WHERE a Jira project role belongs to only one Jira project and that project is team-managed, THE backend SHALL answer its `projectKey` in AC-012.2, and THE web app SHALL show the role as "<role name> (<project key>)"; every other role SHALL have no `projectKey` and be shown by its name. The stored mapping and the body of AC-012.4 SHALL keep the role name without the key, and roles with the same name SHALL be ordered by `projectKey`.
  - AC-012.12: WHEN an Admin saves a mapping with at least one Jira project role while the stored mapping has none, THE web app SHALL first ask with `MSG_NEW_IDENTITY_3` and send the save only when the Admin confirms; WHEN the Admin cancels, it SHALL send nothing and keep the unsaved choices.

### STORY-013: Synchronise users, Project roles and Departments from Jira (brief stories 71, 75, 78)
- As an Admin, I want users, Jira project roles and Jira groups synchronised from Jira and matched by email, and a user
  removed from Jira locked with a hand-over opened, so that I do not create accounts by hand, nobody keeps access and
  no work is lost.
- Sources: brief stories 71, 72, 75, 78; ADR-0005; decisions ID2–ID10, ID13, ID15–ID18. The synchronised set is
  defined by AC-013.4. The run reads Jira only; it never writes to Jira (ADR-0005).
- Acceptance:
  - AC-013.1: THE backend SHALL run the Jira synchronisation of every Active Workspace every `IDENTITY_JIRA_SYNC_INTERVAL_MINUTES` minutes (default 15, at least 5) as a recurring tenant job of `worker`, with at most one run per Workspace at a time.
  - AC-013.2: WHEN a signed-in Admin sends `POST /api/v1/identity/jira-sync` ("Sync now"), THE backend SHALL queue one run for the bound Workspace and answer 202; WHILE a run of that Workspace is queued or running, THE backend SHALL answer 202 and queue no second run.
  - AC-013.3: WHEN a run starts, THE backend SHALL read with the Workspace's Jira App token the site's users with their account type, active state and email, the members of every mapped group, and, for every `ACTIVE` Project, the actors of each mapped Jira project role of its Jira project, expanding each group actor into its members (decision ID17).
  - AC-013.4: THE run SHALL put into the synchronised set only the users of account type `atlassian` that are active in Jira and whose email Jira returns on the Workspace's company domain (ignoring case, the domain of AC-005.15), and SHALL list every other user it read as skipped with one reason: `NOT_A_PERSON`, `INACTIVE`, `EMAIL_HIDDEN` or `OUTSIDE_DOMAIN`.
  - AC-013.5: WHEN a user of the synchronised set matches no Account of the Workspace by email (ignoring case), THE run SHALL claim the email through the `WorkspaceEmailRegistry` port and create an Active Account with source JIRA, the email in lower case and the full name of AC-013.6; IF the registry refuses the email, THEN THE run SHALL create no Account and list the user as skipped with the reason `OTHER_WORKSPACE` (brief story 78). IF the Account is not saved after the claim, THEN THE run SHALL keep the claim (AC-005.16).
  - AC-013.6: WHEN a user of the synchronised set matches an Account, THE run SHALL set the Account's source to JIRA, its full name to the first 100 characters of the Jira display name, and record the Jira account link between the user's Jira account id and the Account under AC-001.79.
  - AC-013.7: WHEN a run computes an Account's mapped groups, THE run SHALL set its Department to the one Active Department its mapped groups name, clear it and set the mark "Department conflict" WHEN they name two or more Departments, and clear both WHEN they name none (decision ID5).
  - AC-013.8: WHILE at least one Jira project role is mapped, THE run SHALL make the `project_membership` rows of each `ACTIVE` Project equal to: a `PROJECT_MANAGER` row for every synchronised Account that is an actor of a role mapped to Project Manager, and a `MEMBER` row for every other synchronised Account that is an actor of a role mapped to Resolver (decision ID18), removing every other row of that Project; a Project may have several `PROJECT_MANAGER` rows (decision ID3), and the rows of a Project that is not `ACTIVE` SHALL stay unchanged.
  - AC-013.9: WHILE no Jira project role is mapped, THE run SHALL change no `project_membership` row.
  - AC-013.10: WHEN a run has set the memberships, THE run SHALL give every Account the Role PROJECT_MANAGER exactly WHILE it has a `PROJECT_MANAGER` row and TICKET_RESOLVER exactly WHILE it has a `MEMBER` row, and SHALL keep its ADMIN and KNOWLEDGE_MANAGER Roles unchanged (decision ID4).
  - AC-013.11: WHEN an Active Account with source JIRA is no longer in the synchronised set, THE run SHALL set its status to `DEACTIVATED` with the reason `REMOVED_FROM_JIRA`, so it loses its session at its next request (AC-001.27) and is refused at sign-in (AC-001.13), and SHALL open its hand-over (AC-013.13).
  - AC-013.12: IF the Account of AC-013.11 is the Workspace's only Active Admin, THEN THE run SHALL leave it Active, add the warning `LAST_ADMIN_REMOVED_FROM_JIRA` to the run result and to its audit event, and deactivate it at the first later run that finds another Active Admin (decision ID10).
  - AC-013.13: WHEN a run deactivates an Account, THE run SHALL open a hand-over that lists every Space the Account manages that has no other Active Account holding KNOWLEDGE_MANAGER with a `space_manager` row for it; a hand-over with no Space SHALL not be opened, and it SHALL close WHEN none of its Spaces is left without another Active Knowledge Manager.
  - AC-013.14: WHEN a signed-in Admin sends `PUT /api/v1/users/{userId}/status` with `status` `DEACTIVATED` and `spaceHandovers` for an Account with an open hand-over, THE backend SHALL apply the Space handovers with the checks and writes of AC-006.14 to AC-006.17 and close the hand-over; the web app SHALL offer this through the existing Hand Over Responsibilities popup from User Detail.
  - AC-013.15: WHEN a `DEACTIVATED` Account with the reason `REMOVED_FROM_JIRA` is in the synchronised set again, THE run SHALL set it `ACTIVE`, clear the reason and close its open Space hand-overs (AC-013.13); an Account an Admin deactivated (reason `ADMIN`) SHALL stay `DEACTIVATED`.
  - AC-013.16: IF an Admin sends `PUT /api/v1/users/{userId}/status` with `status` `ACTIVE` for an Account whose reason is `REMOVED_FROM_JIRA`, THEN THE backend SHALL answer 409 `MSG_NEW_IDENTITY_1` and change nothing, checked after AC-006.12.
  - AC-013.17: THE run SHALL never deactivate, rename or relink an Account with source T_SOLVE that no synchronised user matches (the first Admin of STORY-010 before it is matched).
  - AC-013.18: IF the Workspace has no Jira App token, or a Jira read fails, answers an error or does not answer within 10 seconds after 3 attempts, THEN THE run SHALL commit none of its changes, record the result `FAILED` with the Jira status code, and leave every Account, Role, Department, membership and link as before; the next run SHALL start again from the beginning.
  - AC-013.19: WHEN a signed-in Admin requests `GET /api/v1/identity/jira-sync`, THE backend SHALL answer 200 with the last run of the bound Workspace: start and end time, `RUNNING`, `SUCCEEDED` or `FAILED`, the numbers of Accounts created, updated, deactivated and reactivated, the skipped users (Jira display name and reason, a reason of AC-013.4 or `IDENTITY_CONFLICT` of AC-013.25) and the warnings, and before the first run a null status and null times with zero numbers and empty lists; the Jira mapping screen (AC-012.9) SHALL show it with a "Sync now" button that sends AC-013.2.
  - AC-013.20: WHEN a run creates or changes an Account (status, reason, full name, Roles, Department, memberships or link), THE run SHALL record one `ROLE_CHANGE` audit event per Account through `AuditService`, actor "Jira sync", with the values before and after; a run that changes nothing SHALL record no event (decision ID16).
  - AC-013.21: THE run SHALL read and write only the database of its Workspace and use only that Workspace's Jira App token, so a user, Project or Account of another Workspace is never read or changed.
  - AC-013.22: IF a request of AC-013.2 or AC-013.19 is not signed in, THEN THE backend SHALL answer 401 MSG07; IF the caller lacks the Admin role, THEN 403 MSG08; in both cases it SHALL queue no run and return no run result.
  - AC-013.23: THE backend SHALL publish for every Workspace the gauges `tsolve_jira_sync_last_success_timestamp_seconds{workspace, sync="users"}` (the end time, in Unix seconds, of the last `SUCCEEDED` run) and `tsolve_jira_sync_last_failure_timestamp_seconds{workspace, sync="users"}` (the end time of the last `FAILED` run), read from the stored runs of AC-013.19 once at start-up and then every `TENANT_METRICS_INTERVAL_MINUTES` minutes; a Workspace with no run of that result SHALL have no such series (platform WP-11; platform Task 34).
  - AC-013.24: IF reading one Workspace's runs for AC-013.23 fails, THEN THE backend SHALL leave out only that Workspace's series and log the site name (platform WP-11).
  - AC-013.25: IF a Jira user in the synchronised set shares an email with another Jira user in that set (ignoring case), or the user's Jira account id is already linked to an Account that the run does not match by email, THEN THE run SHALL skip each such user (every user sharing the email) before applying AC-013.5 or AC-013.6, report `IDENTITY_CONFLICT` for each of them, and preserve any existing links involved in the conflict; an Account that one of them would have matched SHALL be left unchanged by that run (not created, updated, deactivated or reactivated, and its `project_membership` rows and Department kept). IF recording a matched user's link fails for any other reason, THEN THE run SHALL keep the earlier link (AC-001.79), report that user as `IDENTITY_CONFLICT`, and leave that user's Account unchanged by the run in the same way (its status, full name, Roles, Department and `project_membership` rows kept).
  - AC-013.26: THE backend SHALL publish for every Workspace of the catalog the gauge `tsolve_jira_connected{workspace}`, at start-up and then every `TENANT_METRICS_INTERVAL_MINUTES` minutes, 1 when the Workspace holds a valid Jira App token or has at least one `SUCCEEDED` users synchronisation run, and 0 otherwise.
  - AC-013.27: IF the token or the runs of one Workspace cannot be read for AC-013.26, THEN THE backend SHALL leave out only that Workspace's series and log the site name, without any token.

### STORY-014: Synchronised fields are read-only, labelled "From Jira" (brief stories 72, 74)
- As an Admin, I want synchronised fields read-only and labelled "From Jira", and to assign Knowledge Managers and
  Admins by hand, so that Jira stays the single source and roles Jira does not know still exist.
- Sources: brief stories 72, 74; ADR-0005; decisions ID4, ID5, ID8, ID12 (revised), ID13.
- Acceptance:
  - AC-014.1: THE backend SHALL add to every `UserAccount` and `UserDetail` (AC-004.9, AC-007.8) the fields `source` (`JIRA` or `T_SOLVE`), `deactivationReason` (`ADMIN`, `REMOVED_FROM_JIRA` or null), `departmentConflict` (boolean) and `handoverOpen` (boolean, AC-013.13).
  - AC-014.2: WHILE User Detail shows an Account with source JIRA, THE web app SHALL show its email, full name, Department and the Roles Project Manager and Resolver read-only, each labelled "From Jira" (the two Roles WHILE no Jira project role is mapped: "From Projects", ID20), and SHALL let the Admin change only Admin, Knowledge Manager, the managed Spaces and the status; WHILE it shows an Account with source T_SOLVE, THE web app SHALL also let the Admin change its Department, and SHALL show the Roles Project Manager and Resolver as not assignable by hand.
  - AC-014.3: WHILE the User List or User Detail shows an Account with `departmentConflict`, `handoverOpen` or the reason `REMOVED_FROM_JIRA`, THE web app SHALL show the mark "Department conflict", "Hand-over open" or "Removed from Jira" beside it.
  - AC-014.4: THE web app SHALL keep the "Add user" action and the `/users/new` route of STORY-005 as the fallback for a person the synchronisation cannot add, with the label "Added by hand" on the Accounts whose source is T_SOLVE in the User List and User Detail (decision ID12).
  - AC-014.5: WHEN a run matches by email an Account with source T_SOLVE (one added under STORY-005), THE run SHALL take it over under AC-013.6 and from then on THE web app SHALL show its synchronised fields read-only under AC-014.2; WHILE no synchronised user matches it, the run SHALL leave it as AC-013.17 says (decision ID12).
  - AC-014.6: WHILE User Detail shows an Account with the reason `REMOVED_FROM_JIRA`, THE web app SHALL disable the Activate action and show `MSG_NEW_IDENTITY_1` beside it.
  - AC-014.7: IF a role update is refused with 400 MSG01 because it changes a synchronised field (AC-007.13), THEN THE web app SHALL keep the unsaved form and show the catalog error.

### STORY-015: Project roles and category Departments for other modules (WP-07, tracker, notification)
- As a developer of `project-integration`, `tracker`, `ticket-review` or `notification`, I want one identity service
  that says who the Project Managers and Resolvers of a Project are and which Department a Jira project category
  maps to, so that every module uses the synchronised roles.
- Sources: tracker "Required from other modules" (`ProjectResolvers`: Resolvers, Project Managers, default Resolver;
  TR7); notification "Required from other modules" (the Account of a UUID); handoff WP-07 ↔ WP-09; decisions ID1,
  ID3, ID14.
- Acceptance:
  - AC-015.1: THE identity module SHALL offer the Spring bean `ProjectRoles` (interface in `vn.tsolve.identity.service`) with `Set<UUID> projectManagers(UUID projectId)`, `Set<UUID> resolvers(UUID projectId)`, `boolean isProjectManager(UUID accountId, UUID projectId)` and `boolean isResolver(UUID accountId, UUID projectId)`, where `projectId` is `project.public_id` and the answers are Account ids.
  - AC-015.2: THE service SHALL count as Project Managers of a Project only the `ACTIVE` Accounts with a `PROJECT_MANAGER` row for it, and as Resolvers only the `ACTIVE` Accounts with a `MEMBER` row for it, so a Project Manager is never also listed as a Resolver of the same Project.
  - AC-015.3: IF an argument is null or names no Project or Account of the bound Workspace, THEN THE service SHALL return an empty set or false and not throw; IF no Workspace is bound, THEN it SHALL throw the exception `TenantScope` throws.
  - AC-015.4: THE identity module SHALL offer the Spring bean `ProjectCategoryDepartments` with `Optional<UUID> departmentOf(String jiraCategoryId)`, answering the public id of the Active Department the stored mapping gives that category in the bound Workspace, and empty for an unmapped category or one whose Department is not Active.
  - AC-015.5: WHEN another module asks `AccountDirectory` for an Account by id, THE service SHALL answer, in the bound Workspace, its id, email, full name and whether it is Active, and nothing for an unknown id.
  - AC-015.6: THE services of AC-015.1, AC-015.4 and AC-015.5 SHALL only read: they SHALL change no row, record no audit event and log no Account, Project or Department id.
  - AC-015.7: WHEN an Account has a `PROJECT_MANAGER` row for a Project that has several Project Managers, THE `ScopeAccessService` SHALL count that Project among the Account's Projects as Project Manager (AC-011.2, AC-011.4) like any other.
  - AC-015.8: THE identity module SHALL implement knowledge-gap's port `KnowledgeGapAssignees`: `search(q, limit)` SHALL return at most `limit` Active Accounts of the bound Workspace holding PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER whose full name or email contains `q` (ignoring case), as `AssigneeOption(id, fullName, email)` ordered by full name, and `isEligible(accountId)` SHALL answer whether that Account is such an Account.
  - AC-015.9: THE identity module SHALL offer the Spring bean `JiraSync` with `UUID requestRun()`, which queues a run of the bound Workspace exactly as AC-013.2 does and returns its run id, or the id of the run already queued or running.
  - AC-015.10: WHEN a run of AC-013.1 or AC-013.2 commits with the result `SUCCEEDED`, THE backend SHALL publish the Spring application event `JiraSyncFinished(UUID workspaceId, UUID runId)` after the commit; a `FAILED` run SHALL publish none.
  - AC-015.11: THE identity module SHALL offer the Spring bean `DepartmentNames` with `Map<UUID, String> names(Set<UUID> departmentIds)`, answering the name of every Department of the bound Workspace whose public id is in the set, whatever its status (Deleted Departments included), and nothing for an unknown id; a null or empty set SHALL answer an empty map. It SHALL only read, as AC-015.6, and IF no Workspace is bound, THEN it SHALL throw the exception `TenantScope` throws.

### STORY-016: Hand over a Project when its Project Manager changes (brief story 77)
- As an Admin, I want a Project Manager change to hand over their review queue and Knowledge gaps and tell both
  people, so that nothing is orphaned.
- Sources: brief story 77; notification spec (WP-14, KAN-513) catalogue N2 PROJECT_HANDED_OVER and
  `NotificationService.notify`; decisions ID11, ID3.
- Acceptance:
  - AC-016.1: WHEN a committed run removes an Account's `PROJECT_MANAGER` row of an `ACTIVE` Project, or deactivates an Account that has one, and the Project has at least one Project Manager after the run (AC-015.2), THE backend SHALL publish the Spring application event `ProjectHandedOver` (Project public id, previous Project Manager's Account id, recipient Account ids, time), whose recipients are the Project Managers that run added to the Project, else every Project Manager the Project still has.
  - AC-016.2: WHEN `ProjectHandedOver` is published, THE backend SHALL call `NotificationService.notify` with the previous Project Manager and the recipients, the type `PROJECT_HANDED_OVER`, the target `PROJECT` (the Project public id, its Jira project key as title, its Department name as `projectName`), the text "Handed over from <previous full name, else email> to <recipients' full names, else emails, comma-separated>", and the event key `<run id>:<previous Account id>`.
  - AC-016.3: WHILE a Project whose Project Manager was removed has no Project Manager, THE backend SHALL keep a pending hand-over of that Project and that previous Project Manager, and SHALL publish AC-016.1 and call AC-016.2 at the first later run that gives the Project a Project Manager, with those Project Managers as recipients, unless AC-016.7 ends it.
  - AC-016.4: IF the `notify` call or a listener of `ProjectHandedOver` throws, THEN THE backend SHALL keep the run's committed changes, keep the hand-over pending and repeat the event and the call at the next run with the same event key, so nobody is told twice (notification AC-001.3). A failure to store the notifications that notification logs and does not throw (notification AC-001.6) is not such a failure: the hand-over is then removed from pending and its notification is lost, which is accepted.
  - AC-016.5: WHEN a run only adds Project Managers to a Project and removes none, THE backend SHALL publish no `ProjectHandedOver` and call no `notify`.
  - AC-016.6: WHEN a Project is handed over, THE backend SHALL move no Solution, review or decision row: the review queue of a Project follows its Project Managers through `ProjectRoles`, and the Knowledge gaps assigned to the previous Project Manager are moved by `knowledge-gap` on `ProjectHandedOver`.
  - AC-016.7: IF the previous Project Manager of a pending hand-over that waits for a Project Manager (AC-016.3) is a Project Manager of that Project again after a run, THEN THE backend SHALL remove that pending hand-over, publish no `ProjectHandedOver` for it and call no `notify`, also when the run gives the Project other Project Managers too.

### STORY-017: Choose Project members without Jira roles (KAN-675)
- As a developer of `project-integration`, I want identity to add and remove Project members, so that memberships and
  the Roles that follow from them are written in one place.
- Sources: decisions ID1, ID2, ID4, ID19, ID20; project-integration STORY-023.
- Acceptance:
  - AC-017.1: THE identity module SHALL offer the Spring bean `ProjectMembers` (interface in `vn.tsolve.identity.service`) with `boolean fromJira()`, `candidates(projectId, role, q, limit)`, `add(projectId, role, accountIds)` and `remove(projectId, accountId)`, in the Workspace bound by `TenantScope`; `fromJira()` SHALL answer true exactly WHILE the stored mapping holds at least one Jira project role.
  - AC-017.2: THE method `candidates` SHALL answer only Active Accounts that are not members of the Project, and for the role Resolver only those with a Jira account link (AC-001.79).
  - AC-017.3: WHEN `add` or `remove` is called, THE service SHALL take the lock that role updates and the synchronisation take before it checks anything, join the caller's transaction, and write all of the change or none of it; saving a Jira mapping SHALL take the same lock.
  - AC-017.4: IF `fromJira()` is true, an Account of `add` is not a candidate, the Account of `remove` is not a member, or it is the only Active Project Manager of the Project, THEN THE service SHALL throw a different exception for each case and change nothing.
  - AC-017.5: WHEN memberships change, THE service SHALL give exactly the Accounts it changed the Roles of decision ID4, so that the new Role applies from their next request (AC-001.26), and keep their Roles ADMIN and KNOWLEDGE_MANAGER.
  - AC-017.6: WHEN `remove` removes a Project Manager, THE service SHALL keep a pending hand-over of that Project and that person, which the next synchronisation run delivers under AC-016.1, AC-016.2 and AC-016.7.

## Retired ids

These acceptance-criterion ids are retired and never reused. STORY-003 (My Solutions, Changelog 2026-12-23): AC-003.6, AC-003.8, AC-003.9, AC-003.11, AC-003.12, AC-003.13, AC-003.17, AC-003.18, AC-003.19, AC-003.20, AC-003.21, AC-003.22, AC-003.23, AC-003.24. STORY-001: AC-001.2, AC-001.4, AC-001.5, AC-001.17, AC-001.19, AC-001.35, AC-001.36, AC-001.37, AC-001.39, AC-001.44, AC-001.45, AC-001.46, AC-001.47, AC-001.49, AC-001.50, AC-001.51 (K1–K14, Changelog 2026-11-05), AC-001.73 (Q4 revised: a Workspace is Active at creation; no `PENDING_SIGN_IN` status). Issue Assist redesign, WP-09 (Changelog 2026-12-05): AC-001.38, AC-001.69, AC-001.70, AC-001.71, AC-001.72, AC-001.75 (the manual Jira link, decision ID15); AC-007.5 and AC-007.18 (Resolver removal, decision ID4); STORY-008 and all its ids AC-008.1 to AC-008.9 (Project handover, decision ID2).

## Out of Scope
- The invitation email, the job that carries it (`InvitationJobQueue`) and its retries → `platform` (the queue) and `worker` (the handler); the Platform Console screen and endpoint that start a creation → `platform-console` (platform AC-013.17, AC-013.18, AC-013.20).
- Standalone Project or Space handover pages, routes, menu actions or mutation endpoints are outside KAN-111 and KAN-112. Reuse the combined popup required by STORY-006–007. KAN-112 does not implement production backend persistence or authorization.
- The Tenant Resolver, MSG119 and MSG120 on ordinary requests, the Forge Invocation Token check, the Tenant
  Context and Database Router, the per-database RLS guard, the Platform / Tenant Registry → `platform` (KAN-196). A Suspended Workspace's site is refused there; its sessions are not ended by this
  module.
- The T-Solve app's panel states MSG62 and MSG74 → `jira-app` (Đặng Tấn Bình, KAN-124); its `api.` endpoint that asked
  `JiraLinkRequestService` for a link request is retired with that service (decision ID15; shared change for WP-01).
- Keycloak itself: its upgrade, its health check and restart, its database backup and the pinned image → DevOps
  (`docs/runbooks/onboard-company.md` for the per-company steps; ADR-0003 for the hosting).
- Adding the Google redirect URI of a company in Google Cloud Console: a manual step of the runbook, not code (K4).
- Which Workspace statuses exist and the call that marks a Workspace Active after a passing test sign-in, the
  Organization id and the Google domain on the Workspace record → `platform` (change request, see the design).
- The Platform Console pages, its Login page that shows MSG135 and MSG06, and what an Operator may do →
  `platform-console` (restored with the HLA, 3/11; owner and issues per the module map).
- The web-app sign-in mechanism → `fe-foundation` change request KAN-198 (decision Q16):
  - `startSignIn`, `useSignInMessage`;
  - the catalog entries;
  - the guards;
  - the global handling of 401 / MSG07 / MSG123 / MSG119 / MSG120;
  - sending `X-TSolve-Background: 1` on polling and real-time requests.
- The landing page per Role, menus and the Workspace Setup redirect → `fe-foundation` (AC-003.1, AC-003.2, done).
- Clearing the chat history in the browser → `fe-foundation` AC-008.1 and `chatbot` AC-002.7. What the chatbot
  backend deletes on `SessionEnded` → `chatbot` (Trần Hải Anh).
- The list of the Solutions a user wrote → `search` (the Mine filter, AC-001.17, AC-006.4). Which Spaces a user can view → `wiki` (the viewable Space lookup).
- For STORY-011 (KAN-118, decision Q3 of 10/11): replacing the per-module access ports with `ScopeAccessService` —
  `ticket` `ProjectAccess` / `StubProjectAccess`, `review` `ReviewWorkspaceAccess`, `triage` `ManagedProjects`, `search`
  `VisibleScope` — is a follow-up of each module; View granted on a Space to a Department or a user by its Knowledge
  Manager (GBR-30), and the Company-wide documents of every Space, → `wiki` (no Space permission table exists yet);
  using the checks inside `@PreAuthorize`.
- Recording sign-ins in the audit log (decision Q15). Sign-in is not an `AuditAction` of be-foundation.
- Signing the user out of Google; self-registration; any identity provider other than Google (Keycloak is the broker,
  not a second provider); any sign-in with a password; an Admin button that resets a person's `sub` (Q11: a runbook
  step until then).
- "My Wiki documents" and the review decision of each Solution (v3460 screen 1.2.1). They are not in UC-03 or
  TS-127, and the Solution list has no filters (decision Q12).
- Managing the Platform Operator allow-list (D36: no use case manages it).
- Issue Assist redesign (WP-09): writing users, roles, groups or Departments back to Jira (ADR-0005); Jira events
  (webhooks or Forge triggers) for user changes — the run of every 15 minutes is the only trigger (decision ID7);
  GitHub and GitLab users; Project Manager or Resolver Roles for an Account added by hand (decision ID12); a Department per user taken from anything but
  Jira groups; several Departments per Account; moving Knowledge gaps (`knowledge-gap`); Project discovery,
  activation and "waiting to complete" (`project-integration`, brief story 76).

### UC-04–08 frontend delivery exclusions
- For STORY-004–008 only: real backend identity endpoints, authentication, session invalidation, audit persistence and production authorization remain unimplemented by this frontend/MSW delivery. The real guarantees belong to the separately specified backend/authentication slices; mock behavior is not evidence of production enforcement.
- Workspace or Department administration, Jira integration, Wiki management, new shared components, dependency changes or redesigning the application shell.
- Real user data or a browser-persistent mock database; the MSW dataset resets with the mock runtime.

## Interface Contracts

### Exposed by this module

**REST.** Each endpoint is added to `frontend/openapi/tsolve-api.yaml` in the same PR as its code.

| Host | Endpoint | Answer |
|------|----------|--------|
| Workspace site, `admin.` | `GET /api/v1/auth/sign-in?returnTo=<path>` (full-page navigation, no session needed) | 302 to Keycloak's authorization endpoint (realm `tsolve`; `tsolve-ops` on `admin.`) with `Set-Cookie: __Host-TSOLVE_AUTHREQ` (AC-001.1, AC-001.28, AC-001.53); a Workspace with no Google domain, no Organization id or not ready: 302 `/login?error=MSG141` (AC-001.48) |
| Workspace site, `admin.` | `GET /api/v1/auth/callback?code=…&state=…` (needs the `__Host-TSOLVE_AUTHREQ` cookie, AC-001.6) | the session is created here: sets `__Host-TSOLVE_SESSION`, 302 to `returnTo` or `/` (AC-001.18, AC-001.29); failure 302 `/login?error=…`, or the Keycloak end-session URL for MSG09 and MSG10 (AC-001.84); every answer expires `__Host-TSOLVE_AUTHREQ` (AC-001.53). On `login.` (Keycloak's host) the backend serves nothing |
| Workspace site, `admin.` | `POST /api/v1/auth/logout` (CSRF) | 200 `{ logoutUrl }` (AC-002.1); the endpoints `GET /api/v1/auth/authorize` and `GET /api/v1/auth/complete` no longer exist (K12) |
| Workspace site | `GET /api/v1/me/spaces` (`operationId` `getMyViewableSpaces`) | `SpaceRef[]` |

**Sign-in error codes:**
- Sent back as `/login?error=<code>` on the Workspace site: MSG06, MSG120, MSG122 (with `google_domain`) and MSG141.
- Sent back as `/login?state=<code>` on the Workspace site, through the Keycloak end-session URL (AC-001.84): MSG09
  and MSG10.
- Sent back on `admin.`: MSG06 and MSG135.
- Shown on Keycloak's themed pages (AC-001.67): MSG06 text, for the failures Keycloak cannot hand back to the callback.

**Security:**
- identity adds its own `SecurityFilterChain` for the sign-in start and the callback, ordered before be-foundation's
  chain, built on Spring Security's OAuth2 client against Keycloak (K7): stateless, no HTTP session, the authorization
  request kept in Redis (AC-001.53, AC-001.55). It allows those two paths without a session (decision Q11, as
  be-foundation Q5 does for Forge). be-foundation's criteria are unchanged.
- A Workspace session puts be-foundation's `TSolveUser` in the security context.
- An Operator session puts a separate Operator principal (email, full name) in the security context, with none of
  the five Roles. `platform-console` checks for it.

**Services:**
- `WorkspaceSignInProvisioner`: `provision`, `check` and `remove` of the Keycloak objects of a Workspace (AC-001.57),
  called by `platform`'s `WorkspaceProvisioning`.
- `JiraAccountLinkLookup`: the Account linked to a ticket tracker account in a Workspace, for `jira-app`. The
  table is `jira_account_links` (D1); one link per ticket tracker account per Workspace.
  `trackerAccountId(UUID accountId)` answers the other direction for the tracker's hand-over (AC-001.83).
- `AccountDirectory`:
  - for `platform-console`: the number of Active and Deactivated Accounts of a Workspace (UC-54), and whether
    any Admin of a Workspace has signed in (D14, UC-56);
  - for every module: an Account by id (a `UUID`), in the caller's Workspace, with its email, full name and whether
    it is Active (AC-015.5; `notification` reads the recipient's email from it).
- `FirstAdminCreator` (the port is declared by `platform`, implemented here; STORY-010): `UUID createFirstAdmin(UUID
  workspaceId, String email)`, called by `platform`'s `WorkspaceProvisioning` inside `TenantContext.runIn(workspaceId)`
  after the email is claimed (platform AC-013.14, AC-013.19). It creates the Account Active with the Role Admin and
  returns its id; the id is the only thing the invitation job carries besides the Workspace id. It also has `boolean hasSignedIn(UUID workspaceId, UUID accountId)` (AC-010.9, AC-010.10; platform WP-11).
- `AccountEmailLookup` (the port is declared by `platform`, implemented here; STORY-010): `String emailOf(UUID workspaceId, UUID accountId)`, read-only, called by `platform` inside `TenantContext.runIn(workspaceId)` for the first-Admin invitation job (AC-010.11; platform AC-013.17).
- Metrics (platform WP-11): `tsolve_active_users_24h{workspace}` (AC-001.81) and `tsolve_jira_sync_last_success_timestamp_seconds` / `tsolve_jira_sync_last_failure_timestamp_seconds{workspace, sync="users"}` (AC-013.23), registered with the `platform` `TenantMetrics` and exposed through `/actuator/prometheus`. No label holds an email or an id.
- `JiraConnectionReader` (for the `platform` gauge collector): whether one Workspace is connected to Jira (AC-013.26,
  AC-013.27); it binds the Workspace itself and throws on a failed read. Gauge `tsolve_jira_connected{workspace}`.
- `WorkspaceAccountReader` (for `platform-console`): the number of Active Accounts of a Workspace, its Active Admins'
  emails, whether an Admin has signed in, the email of one Account, and its sign-in activity since a moment
  (AC-001.85, AC-001.86).
- `ScopeAccessService` (STORY-011): `canAccessDepartment`, `canAccessProject`, `canAccessSpace` (Account id and the
  public UUID of the Department, Project or Space; boolean) and `requireDepartment`, `requireProject`, `requireSpace`
  (throw `ScopeAccessDeniedException`, 403 MSG08), in the Workspace bound by `TenantScope`.
- The Department lookup of be-foundation (`common`): the Department of a Project Manager.
- `SessionEnded` (Spring application event): Account id, Workspace id, session id, reason `LOGOUT` /
  `EXPIRED` / `DEACTIVATED`.
- `ProjectMembers` (STORY-017, decision ID20): `fromJira()`, `candidates`, `add`, `remove`, for `project-integration` STORY-023.
- `ProjectRoles` (STORY-015, decision ID1): `projectManagers(projectId)`, `resolvers(projectId)`,
  `isProjectManager(accountId, projectId)`, `isResolver(accountId, projectId)` — Active Accounts only, a Project may
  have several Project Managers. `project-integration` builds the tracker's port `ProjectResolvers` (Resolvers,
  Project Managers, default Resolver; tracker TR7) from it and its own default Resolver; `notification` senders take
  "the Project Managers of the Project" from it.
- `JiraSync.requestRun()` → run id and the event `JiraSyncFinished(workspaceId, runId)` (AC-015.9, AC-015.10), for `project-integration` (AC-014.4, AC-015.1, AC-020.3); `KnowledgeGapAssignees` (AC-015.8), declared by `knowledge-gap`; `DepartmentNames.names(departmentIds)` (AC-015.11), the names of Departments of any status, for `knowledge-gap` (OD5-A, its `GapDepartmentNames`).
- `ProjectCategoryDepartments` (STORY-015, decision ID14): `departmentOf(jiraCategoryId)`, for the Project
  discovery of `project-integration` (brief story 76).
- `ProjectHandedOver` (Spring application event, STORY-016): Project public id, previous Project Manager's Account
  id, recipient Account ids, time; for `knowledge-gap`, which moves the previous Project Manager's Knowledge gaps.
- Calls `NotificationService.notify` (notification, WP-14) with `PROJECT_HANDED_OVER` (catalogue N2), target
  `PROJECT` (AC-016.2).

**REST (Issue Assist redesign, STORY-012..014).** Each endpoint goes into `frontend/openapi/tsolve-api.yaml` with its code; tag `identity`, Admin only (401 MSG07, 403 MSG08).

| Endpoint | Answer |
|----------|--------|
| `GET /api/v1/identity/jira-mapping` (`getJiraMapping`) | `JiraMapping` (AC-012.1) |
| `GET /api/v1/identity/jira-mapping/options` (`getJiraMappingOptions`) | `JiraMappingOptions` (AC-012.2); 503 MSG06 (AC-012.3) |
| `PUT /api/v1/identity/jira-mapping` (`updateJiraMapping`, CSRF) | `JiraMapping`; 400 MSG01 (AC-012.5) |
| `POST /api/v1/identity/jira-sync` (`startJiraSync`, CSRF) | 202 (AC-013.2) |
| `GET /api/v1/identity/jira-sync` (`getJiraSyncRun`) | `JiraSyncRun` (AC-013.19) |

```yaml
JiraMapping:
  projectRoles: { jiraRoleId: string, jiraRoleName: string, projectRole: enum [PROJECT_MANAGER, RESOLVER] }[]
  groups:       { jiraGroupId: string, jiraGroupName: string, department: DepartmentRef }[]
  categories:   { jiraCategoryId: string, jiraCategoryName: string, department: DepartmentRef }[]
JiraMappingOptions:
  projectRoles: { id: string, name: string, projectKey?: string }[]   # projectKey: AC-012.11
  groups:       { id: string, name: string }[]
  categories:   { id: string, name: string }[]
  departments:  DepartmentRef[]
JiraSyncRun:   # null fields before the first run
  status: enum [RUNNING, SUCCEEDED, FAILED]
  startedAt: date-time
  finishedAt: date-time | null
  created, updated, deactivated, reactivated: integer
  skipped: { jiraDisplayName: string, reason: enum [NOT_A_PERSON, INACTIVE, EMAIL_HIDDEN, OUTSIDE_DOMAIN, OTHER_WORKSPACE, IDENTITY_CONFLICT] }[]
  warnings: string[]   # e.g. LAST_ADMIN_REMOVED_FROM_JIRA
UserAccount / UserDetail add:   # AC-014.1
  source: enum [JIRA, T_SOLVE]
  deactivationReason: enum [ADMIN, REMOVED_FROM_JIRA] | null
  departmentConflict: boolean
  handoverOpen: boolean
```

New catalog message `MSG_NEW_IDENTITY_1` (AC-013.16, AC-014.6): "This user was removed from Jira. Add them back in Jira; T-Solve reactivates them at the next synchronisation."

New catalog message `MSG_NEW_IDENTITY_2` (AC-006.6, AC-006.14): "This user is the only Project Manager of `{project_names}`. Change the Project Manager in Jira and run Sync now, then deactivate this user."

New catalog message `MSG_NEW_IDENTITY_3` (AC-012.12): "Members added in T-Solve will be replaced by the members from Jira. Continue?"

**Stores.** The HLA gives each company its own PostgreSQL database (database per company, ADR-0002), so the account
tables below have no `workspace_id`; the Workspace is the database the tenant context is bound to. Three places:
- **Each company database** (the tenant Liquibase changelog; singular names and `id` keys as the Database Tables baseline (`00-baseline/T-Solve_Database_Tables.md`), but no
  `workspace_id` and no foreign key to a Workspace; the RLS guard in each database is `platform`'s convention):
  - `app_user` (the Account; Java `Account`): email stored lower-case and unique inside that database (GBR-37, D7); the
    Keycloak `sub`, unique and empty until the first sign-in (AC-001.12; no `workspace_id`: the `sub` is unique inside
    one company database); full name (at most 100 characters), empty until the first sign-in; status `ACTIVE` /
    `DEACTIVATED`; the Department of a Project Manager; first and last sign-in time. Email uniqueness across the whole
    platform (one email in one Workspace) is checked through the Tenant Registry's `workspace_email` (a `platform`
    service that identity calls when an Account is added; for the first Admin, `platform` claims the email itself
    before it calls `FirstAdminCreator`, AC-010.6); no index can span the company databases.
  - `user_role` (Java `AccountRole`): the Account's Roles, the four Roles besides Employee, since Employee is implied
    (be-foundation AC-002.2).
  - `jira_account_links` (the D1 name); written by the Jira synchronisation (AC-013.6, AC-001.79).
  - Issue Assist redesign (STORY-012..016): `app_user` gains `source` (`JIRA` / `T_SOLVE`, existing rows `T_SOLVE`),
    `deactivation_reason` (`ADMIN` / `REMOVED_FROM_JIRA`, null) and `department_conflict` (boolean); the Department
    is that of any Account (decision ID5), not only of a Project Manager. New tables: `jira_role_mapping`,
    `jira_group_mapping`, `jira_category_mapping` (STORY-012); `jira_sync_run` with its skipped users (AC-013.19);
    `account_handover` (the open hand-over of AC-013.13, its Spaces) and `project_handover_pending` (AC-016.3,
    AC-016.4). The database rule "at most one `PROJECT_MANAGER` row per Project" is dropped (decision ID3).
- **Keycloak** (its own database `keycloak` on the PostgreSQL server; ADR-0003): the realms `tsolve` and `tsolve-ops`,
  one Organization and one Google identity provider per Workspace, the users it creates at first sign-in, and the
  clients. The tables `sign_in_states` and `hand_off_code` of the earlier design are dropped (K12).
- **Redis** (the shared session store of the HLA): the Workspace and Operator sessions, the in-flight authorization
  requests (AC-001.53), so no API replica keeps a session of its own.

**Header.** `X-TSolve-Background: 1` marks a request that is not user activity (AC-001.25).

### UC-04–07 frontend/MSW exposed contracts
- Existing Admin routes: `/users`, `/users/new`, `/users/:userId` from `users/routes.ts`.
- An API contract stub in `frontend/openapi/tsolve-api.yaml`, generated through orval, for user list/detail and mutations plus the lookup data required by these screens. Endpoint and schema details belong in the design and are frontend mock proposals until agreed with the backend owner.
- Pagination and errors follow guideline 06: `{ content, page: { size, number, totalElements, totalPages } }`; RFC 9457 Problem Details with catalog `code`, `params` and optional `fieldErrors`.
- Mutable MSW handlers live in `frontend/src/features/users/mocks/handlers.ts`, using synthetic Workspace-scoped fixtures and validating rejected operations before changing mock records.
- `UserAccount.id` is a UUID string (`type: string`, `format: uuid`), consistent with the UUID type of `app_user.id`; `/users/:userId` carries that UUID. DepartmentRef and SpaceRef follow the current shared contracts.
- The user-list query `q` has a 100-character maximum after trimming; the mock rejects longer values with 400 MSG02 and parameters `field_name: Search`, `max_length: 100`.

### Required from other modules
- `platform` (KAN-196):
  - the Tenant Resolver for Workspace-site requests, which refuses an unknown or suspended Workspace;
  - the Tenant Context bound before the transaction, with no default fallback, and the Database Router behind it,
    and a way to run the callback's lookups in the context of the state value's Workspace;
  - the Registry lookup: the Workspace record (site name, Google domain, the Keycloak Organization id, status) and
    the `workspace_email` check of email uniqueness across the platform;
  - the two columns `google_domain` and `keycloak_organization_id` on `tenant_workspace`, and a call of
    `WorkspaceSignInProvisioner` inside `WorkspaceProvisioning` create, undo and remove, with the new `create`
    parameter (see the design, "Platform change requests"); a Workspace is Active at creation (platform AC-013.1);
  - the per-database RLS guard convention and the Registry database datasource;
  - `TenantMetrics` (`workspaceTag()`), the Prometheus registry and the `/actuator/prometheus` exposure (platform Task 31), and `WorkspaceCatalog.findAll()` (platform Task 27), for the metrics of AC-001.81 and AC-013.23 (platform WP-11);
  - the port `FirstAdminCreator` and the `WorkspaceProvisioning` service that calls it (platform AC-013.13,
    AC-013.14): the first Admin of a new Workspace is created by this module through that port, after `platform` has
    claimed the email in `workspace_email`; the invitation email and its job (`InvitationJobQueue`) are `platform`'s
    and `worker`'s (platform AC-013.17).
- `be-foundation`: `TSolveUser`, the five Role constants, `ProblemDetail` errors, CSRF (AC-002.11, AC-002.13),
  and `/me` (STORY-003 of be-foundation), whose Department lookup this module implements.
- `fe-foundation` change request KAN-198: `startSignIn(returnTo)` (full-page `GET /api/v1/auth/sign-in`),
  `useSignInMessage()`, the catalog codes of AC-001.42, the global 401 handling, and the
  `X-TSolve-Background: 1` header on requests the web app sends on its own.
- `wiki` (Đặng Nhật Minh): a viewable Space lookup in `common`. It returns the Spaces the Account or its
  Department has View access to, plus the Spaces it manages (Permission Matrix footnote ⁸).
- `jira-app` (Đặng Tấn Bình): asks for sign-in links only after verifying the Forge Invocation Token, and opens
  the returned URL in a new tab.
- `chatbot` (Trần Hải Anh): listens to `SessionEnded` for its server-side retention (chatbot Requirement 7).
- Issue Assist redesign (STORY-012..016):
  - `workspace`: the Workspace's Jira App token and site (`JiraServiceAccount`) for the Jira reads of AC-012.2 and
    AC-013.3, and the company domain (`WorkspaceLookup`, AC-005.15).
  - `jira-app` (Đặng Tấn Bình): the Forge scopes the reads need — users with their email, groups and their members,
    project roles and their actors, project categories, with the Forge scopes and the email permission these reads
    need (to be agreed on WP-01).
  - `worker`: a recurring tenant job per Active Workspace (AC-013.1) and the queue for "Sync now" (AC-013.2).
  - `platform`: `WorkspaceEmailRegistry` (`workspace_email`, AC-013.5); a Jira site belongs to one Workspace only
    (platform AC-004.20, brief story 78).
  - `notification` (WP-14, KAN-513): `NotificationService.notify` with `PROJECT_HANDED_OVER` (AC-016.2).
  - `project-integration` (WP-07): the `ACTIVE` Projects and their Jira project keys and ids, read by the run; it
    consumes `ProjectRoles` and `ProjectCategoryDepartments`.
  - `knowledge-gap` (WP-13): listens to `ProjectHandedOver`.

### Proposed shared changes (for the PO; not edited in this work package)
- `project-integration` (WP-07, Đặng Tấn Bình): implement the tracker's `ProjectResolvers` from identity's
  `ProjectRoles` plus its default Resolver (decision ID1); Project Detail shows members read-only "From Jira" and
  drops "Add member", "Remove" and the "From Jira" suggestion tab (STORY-002, STORY-003, STORY-011, decision ID2);
  a saved Project no longer inserts the caller's `PROJECT_MANAGER` row (AC-005.9, AC-005.11) and a Project may have
  several Project Managers (ID3); "only the Project Manager opens Project Detail" becomes "a Project Manager";
  Project discovery takes the Department of a category from `ProjectCategoryDepartments` (ID14).
- `tracker`: "Required from other modules" — the `identity` row "Find the T-Solve user for a Jira accountId" is
  `JiraAccountLinkLookup`, filled by the synchronisation (ID15).
- `ticket-review`, `ticket-repository`, `triage`: "the Project Manager of the Project" is any Project Manager from
  `ProjectRoles` (ID3); triage's `ManagedProjects` reads `project_membership` with several `PROJECT_MANAGER` rows.
- `notification` (WP-14): the PROJECT_HANDED_OVER row names `identity` (STORY-016) as its sender;
  `AccountDirectory` gives the recipient's email, full name and active state (AC-015.5).
- `knowledge-gap` (WP-13): listen to `ProjectHandedOver` and move the previous Project Manager's Knowledge gaps to
  the recipients.
- `jira-app` (WP-01): retire the "Link account" request to `JiraLinkRequestService` and the panel state that offers
  it (identity AC-001.69–.72 retired, ID15); add the Forge scopes above.
- fe-foundation message catalog: add `MSG_NEW_IDENTITY_1`, `MSG_NEW_IDENTITY_2` and `MSG_NEW_IDENTITY_3`; the `/users/new` route and its menu entry stay (ID12, revised).
- Glossary: no new term; "Project role" is used here only as defined in "Decisions" above.

### UC-04–07 frontend/MSW dependencies
- `fe-foundation`: Admin route guards, `useSession`, shared UI kit, form rules, message catalog, generated API infrastructure and pre-registered feature mocks.
- `workspace`: Workspace email domain, Department choices and Space references, supplied by mock contracts for this delivery.
- `be-foundation`: real authorization and session/error enforcement for future backend integration.

## Definition of Done
- [ ] Every acceptance criterion has a test whose name starts with or cites its AC id; `sdd.ts trace identity`
      passes for STORY-001…003
- [ ] `mvn verify` and the frontend `verify` pass
- [ ] The YAML contract has the endpoints and schemas above; `generate:api` leaves no diff
- [ ] For STORY-012..016: the owners of `project-integration` (WP-07), `jira-app`, `notification`, `knowledge-gap`,
      `tracker` and `ticket-review` have agreed the ports and the shared changes above
- [ ] The owners of `platform`, `platform-console`, `jira-app`, `ticket-repository`, `wiki`, `chatbot` and
      `fe-foundation` have been told what they call or implement

### UC-04–07 frontend delivery checks
- [ ] Every acceptance criterion has a test whose name starts with its AC id; backend-only guarantees are identified as unverified in production.
- [ ] Each Jira story is delivered on its own issue branch and reviewed with the user before its feature commit and before starting the next story.
- [ ] UI verification covers the existing Admin shell at 1366 × 768, keyboard operation, loading, empty, failure and mutation feedback.
- [ ] Frontend format, lint, typecheck, test and build checks pass.
- [ ] API regeneration leaves no diff in generated files after the committed generation output.
- [ ] Shared/API ownership review requirements are preserved; generated files are never hand-edited.

## Sources and decisions — UC-04–07 frontend delivery
- Jira: KAN-107, KAN-108, KAN-109, KAN-110, read from the current user's filtered board on 2026-10-25.
- User decision on 2026-10-25: working frontend with MSW data, prepared for later API integration.
- `frontend/AGENTS.md`; guidelines 01, 02, 06, 07, 08 and 09; existing message catalog including MSG56, MSG57, MSG59, MSG78, MSG111–113, MSG117–118 and MSG_NEW_2.
- `module.md`, `../architecture.md` and `../../02-discovery/context-brief.md`.

<!-- ACCEPTANCE CRITERIA: one testable statement per item, id AC-<story>.<n> (never reuse a
     removed id), in EARS form: THE <system> SHALL <response>, optionally led by
     WHEN <trigger>, WHILE <state>, IF <unwanted condition> THEN, or WHERE <feature is included>.
     A story with a WHEN criterion also gets an IF … THEN criterion for its failure path.
     OUT OF SCOPE: name what is excluded, so it is not built by accident; adding it later is a
     spec change (Changelog row, re-approval).
     OPEN QUESTIONS: where the answer is missing, write [NEEDS CLARIFICATION: <question>] and ask
     the user — never fill the gap with a guess. `bun harnessclaude/hooks/sdd.ts check <module>`
     fails while any remain.
     SPEC EDIT RULE: Any edit to this file that changes business logic, requirements, stories, or
     acceptance criteria MUST add a new row to the Changelog table above (Date, Story if
     applicable, Change summary, Reason). Once the user has approved the spec, any edit locks the
     module's code until they approve the new version (`sdd.ts approve <module>`). -->
