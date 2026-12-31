---
module: platform-console
date: 2026-12-06
owner: BA
---

# Spec: platform-console

> **Platform asks (06/12, KAN-518 / KAN-528):** criteria AC-007.9 (reworded), AC-007.10, AC-010.8, AC-010.9, AC-010.10 and AC-010.11 were added or reworded by the platform owner. Plan and implement them; do not drop or reword them without Hiếu's OK.

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2026-12-31 | STORY-013 | **KAN-726.** New AC-013.13: an open progress panel reads the progress again while its latest attempt is running | AC-013.2 refreshes only the list, so an open panel would show old steps |
| 2026-12-31 | STORY-013 (new), STORY-004 | **KAN-725.** New STORY-013 (AC-013.1–AC-013.12): current step and result of each creation attempt, and readable errors with a log link. AC-004.5 reworded: step names instead of numbers, and no "Nothing was kept" when the undo also failed. AC-004.12 reworded: step names in the mark | The Operator could not see at what step creation is or what failed. Hiếu, KAN-725: steps, progress, what went wrong and its logs |
| 2026-12-28 | — | **KAN-687.** C17 extended: the signed-out pages (Login, Console sign-in, public answer page) belong with the landing page and the sign-up; the two sign-in pages may use a large display heading and a text-free line drawing (hidden on a phone). "No drawings" stays for the signed-in Workspace app and Console. No criterion added, removed or changed | The approved mockup of the signed-out pages has a drawing and a display heading, which C17 forbade (KAN-687 review, finding 1) |
| 2026-12-26 | — | **KAN-666.** C17 reworded: the "Service manual" style also covers the Workspace app and the Console, which no longer keep their own theme. The second decision numbered C17, "When to check Google Workspace", is now C18; AC-001.14 and the 2026-12-06 row name C18. No criterion added or removed, none changes behaviour | One brand from sign-up to daily work: the app had a second logo and a second blue. User decision 26/12, approved as FE Lead (Trần Trung Hiếu) |
| 2026-12-25 | STORY-004 | **KAN-617.** AC-004.12 reworded: the mark of a Sign-up whose failing step is "0" reads "Last approval failed (checks before creation)"; other step values are shown as before, and the backend and contract are unchanged | A bare "0" tells the Operator nothing; user decision 25/12 (Q1 = B) |
| 2026-12-25 | STORY-007, STORY-011 | **KAN-614, spec review.** AC-007.1: the setup stage "Jira connected" and the hover text of AC-007.4 also name Jira. New AC-007.15 (sign-in activity cannot be read). AC-011.4 reworded: it limits what the Console shows, and allows the reads STORY-008 and STORY-009 need | Spec review of 25/12: AC-007.1 and AC-011.4 contradicted AC-007.13, AC-008.3 and AC-009.2; no criterion covered a failed sign-in read |
| 2026-12-25 | STORY-004, STORY-006, STORY-007, STORY-011 | **KAN-614.** Honest health: AC-007.1 and AC-007.3–AC-007.6 and AC-007.8 reworded, new AC-007.11 and AC-007.12 (Health "Unknown" and "Jira not connected", minimum traffic `CONSOLE_FAILING_MIN_REQUESTS`). Sign-ups that need action: AC-004.1 reworded, new AC-004.11 and AC-004.12, AC-006.1 reworded, new AC-006.3, AC-007.7 and AC-007.9 reworded, new AC-011.10 and AC-011.11. Company setup: AC-007.1 and AC-007.2 reworded, new AC-007.13 and AC-007.14, AC-011.4 reworded | Operator dashboard review of 24/12: "No problem" without figures (BUG-594), "Failing" for companies without Jira (BUG-595), stuck Sign-ups not visible (BUG-597). Hiếu's answers Q1–Q5 = A and the 8 defaults of KAN-614, 25/12 |
| 2026-12-24 | STORY-006 | AC-006.1: the counts stand on top of the Workspaces screen, which is the Console home; the Overview page goes | UI review of 24/12: a page with four numbers that all led to another page. User decision 24/12 |
| 2026-12-06 | STORY-001..STORY-011 | Initial spec v2 (WP-12, KAN-511): company sign-up on `tsolve.io.vn/signup` with an emailed 6-digit code, Operator approval through `WorkspaceProvisioning`, overview counts, Workspace load table read from Prometheus with a Grafana link, suspend / reactivate with a reason and a customer email, resending the first-Admin invitation, Operator Audit, Console access. Decisions C1–C12 | Issue Assist redesign, brief `02-discovery/issue-assist-redesign.md` stories 83–89 and 93, handoff WP-12, ADR-0006; user decisions 06/12 recorded in `grilling-decisions.md` (Q1–Q26) |
| 2026-12-21 | STORY-009 | API row `POST /workspaces/<id>/invitation` lists 404, 409 `MSG140` or `MSG06`, 502 `MSG06` (no criterion changed) | Merged backend and contract answer these; Đặng Tấn Bình approved the 404 and 502 additions on 2026-12-21; Task 7 review informational finding 2 |

| 2026-12-06 | STORY-001, STORY-004 | AC-001.14 reworded (plain warning that T-Solve signs in with Google Workspace only); new AC-004.9 (Operator warning and prefilled Reject reason for a Sign-up whose email is not on Google); C15; Microsoft sign-in added to Out of Scope and proposed to the PO | Business-flow review: `fpt.com` runs on Microsoft 365; user decision 06/12 (Q30) |

| 2026-12-06 | STORY-001, STORY-002, STORY-008, STORY-010 | Scope trim C16: removed AC-001.16–AC-001.18 (Turnstile), AC-002.14–AC-002.15 (masking job), AC-008.4 (Workspace Audit Log entry), AC-010.5–AC-010.6 (CSV export); AC-008.7 reworded; new AC-010.7 (failure path of the audit list); their configuration and the `dashboard-audit` request removed; C13 and C12 reworded; the four items added to Out of Scope | User decision 06/12: keep the scope lean, keep every customer convenience |

| 2026-12-06 | STORY-001, STORY-008 | AC-001.14: the Google Workspace (MX) check moves from after the code to the email step, through the new `GET /api/v1/signups/email-checks`, with "Continue anyway" / "Change the email"; new AC-001.19 (its rate limit); the verify answer no longer carries `mxNotGoogle`; C18. AC-008.6 names the exact 409 and error texts | Business-flow review: MX data is public, so warning before the code is easier for the customer; user decision 06/12 |

| 2026-12-06 | STORY-007, STORY-010 | AC-007.9 reworded (`GRAFANA_TENANT_DASHBOARD_URL` with `{siteName}` replaces `CONSOLE_GRAFANA_TENANT_URL` with the Workspace id); new AC-007.10 (no link when the variable is unset); new AC-010.8–AC-010.11 (`OperatorAuditTrail.record(actor, action, siteName, result)` for the ops script, offered in the `ops` profile, listed with the Console's own entries); Configuration and "Required from other modules" updated | Platform design "Ports owed by other modules" (WP-11), Hiếu 06/12 (KAN-518 / KAN-528); answers Q8 = A, Q9 = A |

| 2026-12-15 | STORY-010 | AC-010.4: the Console lists 20 entries per page (was 50), the page size of every list (`PAGE_SIZE`); the backend still accepts up to 50 (AC-010.7 unchanged) | User decision 15/12 (KAN-555): 50 had no reason of its own and would need a change to the shared `DataTable` |

| 2026-12-16 | STORY-006, STORY-007 | AC-007.6: the single filter (All, Has a problem, Active, Suspended) becomes combined filters, Status and Health with several values each, plus the search, kept in the address, with "Clear filters"; the Overview counts open these filters (AC-006.1 unchanged) | User decision 16/12 (KAN-555): filter by several criteria at once |
| 2026-12-16 | STORY-007 | AC-007.1: "last Jira synchronisation" becomes "last synchronisation with its ticket tracker"; the column and the flag reasons say "tracker", not Jira | User decision 16/12 (KAN-555): T-Solve integrates with several ticket trackers |
| 2026-12-16 | STORY-001 | Interface Contracts: the redirect of `GET /links/<token>` is named: `/signup/company#token=…` when valid, `/signup/link?reason=…&email=<masked>` otherwise. No criterion changed | User decision 16/12 (KAN-536): the token stays out of logs and `Referer` (NFR 4) |
| 2026-12-20 | STORY-011, STORY-012 (new) | AC-011.3 reworded: `/` on the base domain shows the landing page instead of redirecting to `/signup`. New STORY-012 (AC-012.1–AC-012.7): the landing page that introduces T-Solve to IT support leads and leads to the sign-up. The sign-up steps of STORY-001 and STORY-002 are restyled in the same base-domain style (C17); no sign-up criterion changed | User request 20/12 (KAN-589): a landing page with the features and a link to sign-up, and a sign-up that is less plain; design approved in the Impeccable review (direction "Service manual", verdict ship) |
| 2026-12-23 | STORY-004 | AC-004.4: 409 texts for a replaced Sign-up and one pending again (BUG-542). AC-004.5 and AC-004.6: a field refusal shows the message of its field and offers Reject, not "Try again". AC-004.7: the timeout check approves only a Workspace with its first Admin recorded, else the Sign-up stays PROVISIONING. New AC-004.10 (creation that succeeds after a new decision). Interface Contracts list the answers the server already gives. All of it must be in the code before the `console` service goes live on staging | Decisions Q14–Q17 of Hiếu, 2026-12-22 (KAN-601; review of PR #646, findings 2, 3, 6, 8) |
| 2026-12-24 | STORY-011 | Add AC-011.7 to AC-011.9: the Console sign-in page, the way to it on 401, and Sign out | BUG-566: identity sends the Operator to `/login` on `admin.`, which was a 404 page. System audit, under the user's delegation of 23/12 |

## Decisions (2026-12-06)

The full question-by-question record is `grilling-decisions.md` in this folder. Guiding rule of the user (06/12):
when a choice trades the customer's convenience against less work, choose the customer's convenience, and keep the
security rules.

| # | Question | Decision |
|---|----------|----------|
| C1 | Split with `platform` (WP-11) | This module: brief stories 83, 84, 85, 86, 88, 93 and the screens of 87 and 89. `platform`: Workspace-labelled metrics, the Grafana "Tenant load" dashboard, stories 90, 91, 92, and `WorkspaceProvisioning` (Q1). |
| C2 | v1 screens | No Operator "create Workspace" form, no Jira site URL at creation (the Admin links Jira in Workspace Setup, UC-10), no separate "invite the first Admin" screen; a "Resend invitation" action replaces it (Q2, Q10). v1 diagrams in `docs/diagrams/` do not apply. |
| C3 | Where a company signs up | `https://tsolve.io.vn/signup` on the base domain; `/` redirects to `/signup`; the API is same-origin `/api/v1/signups/**` (Q3, Q15–Q17). |
| C4 | Sign-up flow | Slack / Atlassian style: work email → 6-digit code (or the "Verify" button of the same email) → company name and site name → submit → Pending approval. The email is proven before the site name is chosen, so a submitted Sign-up holds its site name and Google domain at once (Q4, Q18, Q19, Q22). |
| C5 | Sign-up statuses | PENDING_APPROVAL → PROVISIONING → APPROVED, or PENDING_APPROVAL → REJECTED; a failed or abandoned PROVISIONING returns to PENDING_APPROVAL; a Sign-up replaced by a newer one of the same email becomes REPLACED (Q12, Q14d, Q19). |
| C6 | Account enumeration | The code request answers the same whatever the domain; an existing Workspace of the domain is told only after a correct code (Q23). |
| C7 | Free and non-Google email | Free-mail domains are refused before a code is sent; a domain whose MX is not Google is warned, not refused, and flagged to the Operator (Q25). |
| C8 | Company name and site name | Company names may repeat; the site name follows the existing platform rule (1–63, RFC 1123, reserved names) and is suggested from the company name; it cannot change later (Q26). |
| C9 | Two Operators at once | Optimistic locking: the first action wins, the second gets 409 with who acted and when; nothing is changed or audited for the loser (Q14). |
| C10 | Load table | Refreshed every 30 seconds while the tab is visible; "Failing" and "Heavy" flags from configured thresholds; problem rows first; Prometheus down leaves the catalog columns working (Q6, Q13). |
| C11 | Suspend / reactivate | Preset reason plus note, both actions; every Admin of the Workspace gets an email; the Operator may withhold the reason from the customer (Q5). |
| C15 | Companies not on Google Workspace (e.g. `fpt.com`, whose MX is Microsoft 365) | Known product limit: T-Solve signs in with Google only (ADR-0003). The sign-up warns in plain words and is not refused; the Operator sees the warning and a prefilled Reject reason (AC-001.14, AC-004.9). Sign-in with Microsoft is proposed to the PO for a later version; no change to WP-12 scope (Q30, user decision 06/12). |
| C18 | When to check Google Workspace | On the email step, before the code is sent, through a public email check: MX records are public DNS data, so checking early reveals nothing new, and a company on Microsoft 365 learns of the limit before it reads any email. Whether a domain already has a Workspace stays hidden until the code is right (C6) (user decision 06/12). |
| C13 | Bots on the code request | No CAPTCHA: the per-email and per-IP limits and the emailed code are the protection (Q8; Turnstile was chosen, then cut on 06/12 because the customer gains nothing from it). |
| C17 | "Service manual" style (20/12, KAN-589; extended 26/12, KAN-666; 28/12, KAN-687) | T-Solve has one visual style, "Service manual", on the landing page, the sign-up steps, the Workspace app and the Console: white paper, navy rules, blue #2F4FE0 actions, caution yellow notes, corners up to 4px, Archivo condensed for headings and Inter for text. The landing page and the sign-up steps also use large display headings, outlined chapter numerals and line drawings with hatching. The signed-out pages (Login, Console sign-in, the public answer page) belong with the landing page and the sign-up, not with the signed-in app: the two sign-in pages may use a large display heading and a text-free line drawing (hidden on a phone). The signed-in Workspace app and Console use the style at working density: Archivo only for page, ticket, section and dialog titles and for short figures and labels, Inter for all other text, and no drawings. Red marks only errors and destructive actions; caution yellow marks what needs attention. Archivo is served with its Vietnamese letters. The landing page and sign-up are recorded in `04-plans/platform-console/landing-design.md`; the Workspace app and the Console in `frontend/guidelines/07-ui-and-styling.md`. |
| C16 | Scope trim (06/12) | Keep every feature the defence board asked for and every one that makes the customer's life easier; cut what the customer never sees: Turnstile, masking Sign-up emails after 90 days, CSV export of the Operator Audit, the Workspace Audit Log entry on suspend (the Admin email already tells the company). All four are listed under Out of Scope. |
| C14 | Builder check (06/12) | AC-001.11: the polling page receives its own verification token when the email is verified on another device. AC-004.7: a timed-out PROVISIONING whose Workspace was in fact created becomes APPROVED, not PENDING_APPROVAL, so a re-approve never collides with its own Workspace. Refined 22/12: only once that Workspace has its first Admin recorded (AC-004.7). |
| C12 | Operator Audit | Append-only, kept forever, filterable on screen; a Sign-up's email is stored masked in it (Q9, trimmed by C16). |

## Requirements

### Functional
1. A company signs up by itself on `tsolve.io.vn/signup`: proves its work email with a code, chooses its site name and
   waits for approval (STORY-001, STORY-002, STORY-003).
2. A Platform Operator approves a Sign-up, which creates the Workspace, or rejects it with a reason (STORY-004,
   STORY-005).
3. A Platform Operator sees counts of Workspaces by status and of Sign-ups waiting (STORY-006).
4. A Platform Operator sees each Workspace's load and health, problem Workspaces first, with a link to Grafana
   (STORY-007).
5. A Platform Operator suspends and reactivates a Workspace with a reason, and the company is told (STORY-008).
6. A Platform Operator resends the first-Admin invitation while no Admin has signed in (STORY-009).
7. Every Operator action is recorded in the Operator Audit (STORY-010).
8. Only a Platform Operator reaches the Console; the sign-up pages are public (STORY-001, STORY-011).
9. A Platform Operator sees the progress and errors of each new company site (STORY-013).

### Non-Functional
1. Each acceptance criterion has a test named with its id; `sdd.ts trace platform-console` passes.
2. Backend code lives in `vn.tsolve.console`; its tables (`workspace_signup`, `signup_email_code`,
   `operator_audit_entry`) are in the catalog database, added by a catalog changeset; it reads Workspace data only
   through `WorkspaceCatalog`, `WorkspaceProvisioning` and the ports of "Required from other modules".
3. Frontend code lives in `features/platform-console` (Console on `admin.`) and `features/signup` (base domain),
   uses the generated API client, TanStack Query, MSW and the UI kit, and adds no npm dependency.
4. Personal data: a Sign-up email, a code and a link token never appear in logs or error responses; codes and link
   tokens are stored only as hashes.
5. Every limit, threshold and time named in this spec is a configuration value (`.env`, names under Interface
   Contracts) with the default given here; changing one needs a restart and no code change, so that the operations team
   can tune them to the server's measured capacity (load test, platform STORY-014). The defaults are proposals, not
   yet checked on real traffic (user decision 06/12).
6. Backend `mvn verify` and the frontend checks of `frontend/AGENTS.md` pass; `npm run generate:api` leaves no diff.

## User Stories

### STORY-001: Prove a work email with a code (brief 83, 84)
- As a company, I want to prove my work email with a code sent to it, so that T-Solve knows the first Admin is
  really me before I choose my site.
- Acceptance:
  - AC-001.1: WHEN a visitor sends `POST /api/v1/signups/codes` with a valid email whose domain is not a free-mail domain, THE backend SHALL store a new 6-digit code for that email (hash only), expire every earlier code of that email, queue one email whose subject starts with the code and whose body holds the code and a one-use "Verify" link, and answer 202 with an attempt id and the masked email (first letter, `***`, `@domain`).
  - AC-001.2: THE answer of AC-001.1 SHALL be identical whether or not the email's domain already belongs to a Workspace, has a Sign-up, or has a pending Sign-up (C6).
  - AC-001.3: IF the email is missing or not a single valid address, THEN THE backend SHALL answer 400 with `MSG01` or the field error "Please enter a valid email address." on field `email`, and send nothing.
  - AC-001.4: IF the email's domain is in `SIGNUP_FREE_EMAIL_DOMAINS` (default `gmail.com,yahoo.com,outlook.com,hotmail.com,live.com,icloud.com`), THEN THE backend SHALL answer 422 on field `email` with "Please use your company email address." and send nothing; THE sign-up page SHALL show this as soon as the email field loses focus, before any code is requested.
  - AC-001.5: IF a code was sent to the same email less than `SIGNUP_CODE_RESEND_SECONDS` (default 60) ago, or `SIGNUP_CODE_MAX_PER_EMAIL_HOUR` (default 5) codes were sent to it within the last hour, or the caller's IP requested `SIGNUP_CODE_MAX_PER_IP_HOUR` (default 10) codes within the last hour, THEN THE backend SHALL answer 429 with a `Retry-After` header and send nothing.
  - AC-001.6: WHEN a visitor sends `POST /api/v1/signups/codes/verify` with the attempt id and the code of an unexpired, unlocked code, THE backend SHALL mark the email verified, consume the code and its link token, and answer 200 with a verification token valid for `SIGNUP_VERIFIED_MINUTES` minutes.
  - AC-001.7: IF the code is wrong, THEN THE backend SHALL answer 422 "The code is not correct." with the number of tries left; IF it is the `SIGNUP_CODE_MAX_ATTEMPTS`-th (default 5) wrong code, THEN THE backend SHALL lock that code and answer 422 "Too many wrong codes. Request a new code."
  - AC-001.8: IF the code is older than `SIGNUP_CODE_TTL_MINUTES` (default 10), locked, consumed or replaced by a newer code, THEN THE backend SHALL answer 422 with the reason ("This code has expired.", "Too many wrong codes. Request a new code.", "This code was already used.", "A newer code was sent. Use the latest email.") and verify nothing.
  - AC-001.9: WHEN the "Verify" link of the email is opened while its code is valid, THE backend SHALL verify the email as AC-001.6 says and redirect to `/signup` at the company step, on whatever device opened it.
  - AC-001.10: IF the "Verify" link is expired, already used, replaced, locked or unknown, THEN THE sign-up page SHALL show the matching reason of AC-001.8 (or "This link is not valid." for an unknown token) with the action "Send a new code to `a***@acme.com`" (or "Continue sign-up" when it was already used on this browser, "Start sign-up" when unknown), never the full email.
  - AC-001.11: WHILE the sign-up page waits on the code step, THE page SHALL ask `GET /api/v1/signups/attempts/` + attempt id every 3 seconds; once the email was verified on another device, THE backend SHALL answer with a verification token for that attempt (the attempt id is a random 128-bit secret known only to the browser that requested the code) and THE page SHALL move to the company step by itself.
  - AC-001.12: WHEN a code is correct and the email's domain already belongs to an Active or Suspended Workspace, THE backend SHALL answer 200 with that Workspace's site address instead of a verification token, and THE page SHALL show "Your company already has a T-Solve Workspace at `<site address>`." with the button "Open Workspace" and no way to continue the sign-up.
  - AC-001.13: THE code input SHALL accept a pasted 6-digit code into its six boxes and SHALL verify by itself once six digits are entered; THE "Resend code" button SHALL show the seconds left before it can be used.
  - AC-001.14: WHEN the email field loses focus on a company email, THE sign-up page SHALL call `GET /api/v1/signups/email-checks` with the email, and THE backend SHALL look up the MX records of its domain (3-second timeout); IF none of them is a Google mail server (`aspmx.l.google.com` or `*.googlemail.com` / `*.google.com`), or the lookup fails, THEN THE page SHALL show, before any code is sent, the warning "T-Solve can only sign people in with Google Workspace for now. Your company's email does not seem to run on Google, so your people may not be able to sign in." with the buttons "Continue anyway" and "Change the email"; the sign-up is not refused, and the code request (AC-001.1) SHALL record the flag `mxNotGoogle` on the attempt, which the Sign-up carries (C7, C15, C18).
  - AC-001.19: IF one IP calls the email check of AC-001.14 more than `SIGNUP_EMAIL_CHECK_MAX_PER_IP_MINUTE` (default 30) times within the last 60 seconds, THEN THE backend SHALL answer 429 and THE page SHALL let the visitor request the code without the warning; the code request still records `mxNotGoogle`.
  - AC-001.15: THE verification token of AC-001.6 SHALL stay valid for `SIGNUP_VERIFIED_MINUTES` (default 30) and THE company step SHALL show "You have 30 minutes to finish your sign-up."; THE backend SHALL delete codes and link tokens 24 hours after they stop being valid.

### STORY-002: Choose the site and submit the Sign-up (brief 83, 84)
- As a company, I want to choose my company name and site name with instant feedback, so that I learn of a mistake
  before anyone reviews my Sign-up.
- Acceptance:
  - AC-002.1: WHEN the company name is typed and the site name has not been edited by the visitor, THE page SHALL fill the site name with a suggestion: Vietnamese diacritics removed, lower case, runs of other characters replaced by one `-`, the words "công ty", "cty", "tnhh", "cổ phần", "cp", "jsc", "co., ltd", "ltd", "llc", "inc" removed, trimmed to 63 characters; WHEN the visitor edits the site name, THE page SHALL stop filling it.
  - AC-002.2: WHEN the site name changes, THE page SHALL call `GET /api/v1/signups/site-names/` + name (after 300 ms without typing) and show "available" with the preview `https://<site name>.tsolve.io.vn`, or the refusal of AC-002.3.
  - AC-002.3: IF the site name breaks the platform rule (RFC 1123 label, 1–63 characters, platform AC-002.4), THEN THE answer SHALL be `MSG126`; IF it is reserved (`admin`, `login`, `api`, `www`, `grafana`, `staging`), `MSG139`; IF it is the site name of a Workspace or of a Sign-up in PENDING_APPROVAL or PROVISIONING, `MSG125` with up to three free suggestions (the name with `-vn`, with the year, without hyphens).
  - AC-002.4: IF the site-name check carries no valid verification token (AC-001.6), THEN THE backend SHALL answer 401 and check nothing; IF one verification token is used for more than `SIGNUP_SITE_CHECK_MAX_PER_TOKEN_MINUTE` (default 30) checks within the last 60 seconds (sliding window), THEN THE backend SHALL answer 429 with `Retry-After`, and THE page SHALL show "Checking…" and check again after that time instead of an error.
  - AC-002.5: THE company name SHALL be required, 1–200 characters after trimming, any printable characters including Vietnamese; IF it is blank, THEN `MSG01`; IF longer, THEN "The company name must be at most 200 characters."; two Sign-ups or Workspaces MAY have the same company name (C8).
  - AC-002.6: THE site-name field SHALL show "The site name cannot be changed after the Workspace is created."
  - AC-002.7: WHEN a visitor sends `POST /api/v1/signups` with a valid verification token, a company name and a free site name, THE backend SHALL store one Sign-up in PENDING_APPROVAL with the company name, the site name, the email in lower case, the Google domain (the part after `@`), the `mxNotGoogle` flag and the time, consume the verification token, answer 201, and queue the email "We received your sign-up" with the site name and the next step.
  - AC-002.8: WHILE a Sign-up is PENDING_APPROVAL or PROVISIONING, THE backend SHALL hold its site name and its Google domain: a database unique constraint SHALL let no second open Sign-up and no Workspace have the same site name or Google domain.
  - AC-002.9: IF the verification token is missing, expired or used, THEN THE backend SHALL answer 401 "Please verify your email again." and the page SHALL return to the email step with the email filled in.
  - AC-002.10: IF the site name or the Google domain was taken between the check and the submit, THEN THE backend SHALL answer 409 with `MSG125` on `siteName` or `MSG138` on `email`, and THE page SHALL keep every value typed so that only the site name has to change.
  - AC-002.11: WHEN the email already has a Sign-up in PENDING_APPROVAL, THE new submit SHALL replace it: the earlier Sign-up becomes REPLACED (its hold released) in the same transaction as the new one is stored (C5).
  - AC-002.12: IF the email's earlier Sign-up is in PROVISIONING, THEN THE backend SHALL answer 409 "Your workspace is being created. Check your email in a few minutes." and store nothing.
  - AC-002.13: WHEN the Sign-up has been stored, THE page SHALL show "Thanks! Your sign-up is waiting for approval. We will email `<email>` when it is done."

### STORY-003: Sign-up emails to the company (brief 85)
- As a company, I want an email at each step of my Sign-up, so that I always know where it stands without
  contacting T-Solve.
- Acceptance:
  - AC-003.1: THE backend SHALL send every Sign-up email (code, received, rejected) through the `worker` email outbox, in English, after the transaction that caused it commits, with no Workspace bound (see "Required from other modules").
  - AC-003.2: WHEN a Sign-up is approved, THE company SHALL receive only the existing first-Admin invitation of platform AC-013.17, which gives the Workspace site address; this module sends no other approval email.
  - AC-003.3: WHEN a Sign-up is rejected, THE backend SHALL queue the email "Your T-Solve sign-up was not approved" with the Operator's reason and a link to `/signup` that refills the company name and the email.
  - AC-003.4: IF queueing a Sign-up email fails, THEN THE action that caused it SHALL stay done, THE failure SHALL be logged without the email address, and the Console SHALL show "The email could not be queued." to the Operator for a reject.
  - AC-003.5: WHEN a Sign-up's provisioning fails, THE company SHALL receive no email; it still sees the Sign-up as waiting (C5).

### STORY-004: Review and approve a Sign-up (brief 85)
- As a Platform Operator, I want to approve a Sign-up in one click and have it create the Workspace by itself, so
  that onboarding needs no manual steps.
- Acceptance:
  - AC-004.1: WHEN an Operator opens Sign-ups, THE Console SHALL list the Sign-ups in PENDING_APPROVAL and PROVISIONING, those that need action (AC-004.11, AC-004.12) first and then oldest first, each with the company name, site name, Google domain, email, time, status, its mark of AC-004.11 or AC-004.12 when it has one, the label "MX is not Google" when flagged, and the label "Being approved by `<Operator>`" while PROVISIONING; a tab SHALL list REJECTED and APPROVED ones, newest first.
  - AC-004.2: WHEN an Operator sends `POST /api/v1/console/signups/` + id + `/approve` with the version they saw, THE backend SHALL in one short transaction move the Sign-up from PENDING_APPROVAL to PROVISIONING with that Operator and time (only if status and version still match), then call `WorkspaceProvisioning.create(siteName, email, googleDomain, companyName)` outside that transaction.
  - AC-004.3: WHEN `create` returns, THE backend SHALL move the Sign-up to APPROVED with the Workspace id, record `SIGNUP_APPROVED` in the Operator Audit, and answer 200 with the Workspace site address; THE Console SHALL show "Workspace created. Its site is `<address>`." (`MSG128`).
  - AC-004.4: IF the Sign-up's status or version no longer matches when the Operator approves or rejects, THEN THE backend SHALL change nothing and answer 409 with the current status, the Operator who acted and the time, and THE Console SHALL show the text of that status and reload the row (C9): for APPROVED, REJECTED or PROVISIONING, "This sign-up was already `<approved / rejected / being approved>` by `<Operator>` at `<time>`."; for REPLACED, "This Sign-up was replaced by a newer one."; for PENDING_APPROVAL, "This Sign-up is pending again. Review it once more.".
  - AC-004.5: IF `create` fails (platform undoes its steps, AC-013.6), THEN THE backend SHALL move the Sign-up back to PENDING_APPROVAL keeping its hold, record `SIGNUP_APPROVE_FAILED` with the failing step in the Operator Audit, and answer 502 with the step and whether parts were left behind; THE Console SHALL show "The workspace could not be created (`<step name>`). Nothing was kept. Try again." with the step shown as AC-004.12 says (`unknown` is the step of a failure that carries no step number) and Approve enabled, except for a field refusal (AC-004.6); WHERE parts were left behind, the second and third sentences SHALL be those of AC-013.8.
  - AC-004.6: IF `create` refuses a field (platform AC-013.13), THEN THE answer SHALL name the field and its message, and THE Console SHALL show that message without "Try again" and offer Reject, with Approve still enabled on the row; the message is `MSG155` for an email of another Workspace, `MSG125` or `MSG138` for a site name or Google domain that a Workspace holds (for example one made by the ops script), `MSG139` or `MSG126` for a reserved or invalid site name, and otherwise the sentence of the refusal. WHERE a Workspace holds the site name or the Google domain, the Reject reason SHALL be prefilled "The site name `<name>` is no longer available. Please sign up again with another site name." (or the Google-domain wording).
  - AC-004.7: IF a Sign-up stays in PROVISIONING longer than `SIGNUP_PROVISIONING_TIMEOUT_MINUTES` (default 10), THEN a recurring check SHALL look up the catalog: WHERE a Workspace with the Sign-up's site name and Google domain has its first Admin recorded, it SHALL move the Sign-up to APPROVED with that Workspace id and record `SIGNUP_APPROVED`; WHERE that Workspace has no first Admin recorded, it SHALL leave the Sign-up in PROVISIONING and log an ERROR with ids only (operations clean it up); WHERE no such Workspace exists, it SHALL move the Sign-up back to PENDING_APPROVAL and record `SIGNUP_APPROVE_FAILED` with the step "timeout".
  - AC-004.8: WHILE a Sign-up is PROVISIONING, THE Console SHALL disable its Approve and Reject buttons.
  - AC-004.9: WHERE a Sign-up carries `mxNotGoogle`, THE Console SHALL show "This company's email does not seem to run on Google Workspace; its people may not be able to sign in." next to Approve, and its Reject dialog SHALL open with the reason prefilled "T-Solve can only sign people in with Google Workspace for now, and your company's email does not run on Google. We will contact you when other sign-in options are available." (C15).
  - AC-004.10: IF `create` succeeds after its Sign-up was decided again, THEN THE backend SHALL change nothing in the Sign-up, log an ERROR with the Sign-up id and the Workspace id, and answer that approve request 409 as AC-004.4 says; this excludes a Sign-up that the timeout check (AC-004.7) has already approved with that same Workspace, where THE backend SHALL answer 200 as AC-004.3 says.
  - AC-004.11: WHILE a Sign-up has been in PROVISIONING longer than `SIGNUP_PROVISIONING_TIMEOUT_MINUTES`, THE Console SHALL mark it "Creation stuck since `<time>`", the time being when it was approved; its Approve and Reject buttons stay disabled (AC-004.8) and it is cleared as AC-004.7 says.
  - AC-004.12: WHILE a Sign-up is PENDING_APPROVAL and its last approval failed (AC-004.5, AC-004.7), THE Console SHALL mark it "Last approval failed (`<step name>`)" with the name of the failing step (platform AC-013.32), "checks before creation" for step "0", and `timeout` or `unknown` as they are; the backend and the contract keep returning the step number.

### STORY-005: Reject a Sign-up (brief 85)
- As a Platform Operator, I want to reject a Sign-up with a reason, so that the company knows what to fix.
- Acceptance:
  - AC-005.1: WHEN an Operator sends `POST /api/v1/console/signups/` + id + `/reject` with a reason of 1–500 characters and the version they saw, THE backend SHALL move the Sign-up from PENDING_APPROVAL to REJECTED with the reason, Operator and time, release its hold, record `SIGNUP_REJECTED` with the reason in the Operator Audit, and queue the email of AC-003.3.
  - AC-005.2: IF the reason is blank or longer than 500 characters, THEN THE backend SHALL answer 400 on field `reason` (`MSG01` or "The reason must be at most 500 characters.") and change nothing.
  - AC-005.3: IF the Sign-up is not PENDING_APPROVAL or the version differs, THEN THE backend SHALL answer as AC-004.4 says.

### STORY-006: Platform overview (brief 86)
- As a Platform Operator, I want counts of Workspaces by status and of Sign-ups waiting, so that I see the platform
  at a glance.
- Acceptance:
  - AC-006.1: WHEN an Operator opens the Console home, THE Console SHALL open Workspaces and show on top of its table the number of Active Workspaces, of Suspended Workspaces, of Workspaces flagged "Failing", of Sign-ups in PENDING_APPROVAL ("Sign-ups waiting") and of Sign-ups marked by AC-004.11 or AC-004.12 ("Sign-ups need action"; one marked by AC-004.12 is counted in both), each opening its filtered list when clicked, the last one the open Sign-ups with the marked ones first.
  - AC-006.2: IF Prometheus cannot be reached, THEN THE "Failing" count SHALL show "—" and THE Workspace and Sign-up counts, which come from the catalog, SHALL still show.
  - AC-006.3: IF a refresh of the counts fails, THEN THE Console SHALL keep showing the last numbers it read.

### STORY-007: Workspace load table (brief 87, 89)
- As a Platform Operator, I want a table of every Workspace's load and health, problem Workspaces first, so that I
  see which Workspace is heavy or failing.
- Acceptance:
  - AC-007.1: WHEN an Operator opens Workspaces, THE Console SHALL list every Workspace with company name, site name and Google domain together, status, users (Active Accounts), setup stage (AC-007.13), last sign-in of the company, number of users who signed in during the last 7 days, requests per minute (mean of the last 5 minutes), error rate (share of 5xx responses in the last 5 minutes), users active in 24 hours, jobs waiting now, jobs failed in 24 hours, AI calls since 00:00 Asia/Ho_Chi_Minh as successful and failed calls (for example "120, 3 failed"), storage (database plus object storage) and the time and result of the last synchronisation with its ticket tracker; it SHALL name no ticket tracker except in the label "Jira not connected" (AC-007.12), the setup stage "Jira connected" (AC-007.13) and the hover text "This company has not connected Jira" (AC-007.4), and SHALL show "—" under "Last tracker sync" for a company that is not connected.
  - AC-007.2: THE load columns (requests per minute, error rate, users active in 24 hours, jobs, AI calls, storage, last synchronisation) and the Jira connection signal (identity AC-013.26) SHALL be read from Prometheus with the queries of the metrics `platform` publishes per Workspace, the source Grafana uses (brief story 90); THE users column, the last sign-in, the 7-day number (identity AC-001.85), whether an Admin has signed in and the Workspace's creation time SHALL come from the ports of "Required from other modules".
  - AC-007.3: THE Console SHALL flag a Workspace "Failing" when its error rate is above `CONSOLE_FAILING_ERROR_RATE` (default 0.05) with at least `CONSOLE_FAILING_MIN_REQUESTS` (default 20) requests in the last 5 minutes, or a job failed in the last 24 hours, or its last synchronisation failed, or its last synchronisation is older than `CONSOLE_STALE_SYNC_HOURS` (default 24), the two synchronisation reasons not applying to a Workspace that is not connected (AC-007.12); and "Heavy" when its requests per minute are above `CONSOLE_HEAVY_RPM` (default 300) or its jobs waiting are above `CONSOLE_HEAVY_JOBS_WAITING` (default 100); a Suspended Workspace SHALL get no flag and show "—" under Health.
  - AC-007.4: WHEN the pointer rests on a flag, "Unknown" or "Jira not connected", THE Console SHALL show each reason, with its value and threshold where it has them (for example "Error rate 8.2 % (limit 5 %)").
  - AC-007.5: THE table SHALL sort by default with "Failing" first, then "Heavy", then "Unknown", then "Jira not connected", then the rest, each by requests per minute descending, and SHALL sort by any column the Operator clicks.
  - AC-007.6: THE table SHALL offer filters that combine: Status (Active, Suspended) and Health (Failing, Heavy, Unknown, Jira not connected, No problem), each taking several values, and a search on company name or site name; a Workspace SHALL be listed when it matches any chosen value of each group with a choice and the search; "No problem" SHALL list only Active Workspaces with no flag, not "Unknown" and not "Jira not connected"; THE chosen filters SHALL be kept in the page address, and "Clear filters" SHALL remove them all at once.
  - AC-007.7: WHILE the browser tab is visible, THE Console SHALL refresh the table and the counts of AC-006.1 every `CONSOLE_REFRESH_SECONDS` (default 30) and show "Updated at `<time>`"; WHILE it is hidden, THE Console SHALL not refresh; a Refresh button SHALL refresh both at once.
  - AC-007.8: IF Prometheus cannot be reached or a query fails, THEN THE table SHALL still show the catalog columns, status and users, show "—" in each load column, read "Unknown" (never "No problem") under Health for each Active Workspace, show the banner "Load figures are unavailable. Try again later.", and keep Suspend and Reactivate usable.
  - AC-007.9: THE row of each Workspace SHALL link, next to Health, to its Grafana "Tenant load" dashboard, `GRAFANA_TENANT_DASHBOARD_URL` with `{siteName}` replaced by the Workspace's site name (no encoding needed: a site name is an RFC 1123 label), opened in a new tab (platform WP-11).
  - AC-007.10: IF `GRAFANA_TENANT_DASHBOARD_URL` is not set or holds no `{siteName}`, THEN THE Console SHALL show no Grafana link and THE backend SHALL log one WARN at start-up naming the variable, and the Console SHALL work as before (platform WP-11).
  - AC-007.11: IF an Active Workspace has no "Failing" or "Heavy" flag and its failed jobs, waiting jobs or Jira connection signal is missing, THEN THE Console SHALL show "Unknown" under its Health; no traffic and no first synchronisation yet SHALL not by themselves make it "Unknown".
  - AC-007.12: WHEN the Jira connection signal of an Active Workspace says it is not connected (identity AC-013.26), THE Console SHALL show "Jira not connected" under its Health, which by itself SHALL not be "Failing" nor be counted in the "Failing" count; a Workspace with another problem, such as a failed job, shows both.
  - AC-007.13: THE setup stage of a Workspace SHALL be the latest step done in the order "Approved", "Admin signed in", "Jira connected" (identity AC-013.26), "First sync worked" (the people synchronisation), followed by the whole days since the Workspace was created; WHEN the last step is done, it SHALL read "Set up" without days; the column SHALL be sortable and has no filter.
  - AC-007.14: IF a step of the setup stage cannot be read, THEN THE Console SHALL show "Unknown" as the stage.
  - AC-007.15: IF the sign-in activity of a Workspace cannot be read (identity AC-001.86), THEN THE Console SHALL show "—" under last sign-in and the 7-day number and still list the row.

### STORY-008: Suspend and reactivate a Workspace (brief 88)
- As a Platform Operator, I want to suspend and reactivate a Workspace with a reason, and the company to be told, so
  that I handle one tenant's incident without touching the others.
- Acceptance:
  - AC-008.1: WHEN an Operator confirms Suspend on an Active Workspace (dialog `MSG129`) with a preset reason (Load affecting other Workspaces, Security incident, Requested by the company, Terms violation, Other), a note (required for Other, at most 500 characters) and the box "Share the reason with the company" (ticked by default), THE backend SHALL call `WorkspaceProvisioning.suspend`, record `WORKSPACE_SUSPENDED` with reason, note and the box in the Operator Audit, and answer 200; THE Console SHALL show `MSG130`.
  - AC-008.2: WHEN an Operator confirms Reactivate on a Suspended Workspace (dialog `MSG131`) with the same fields, THE backend SHALL call `WorkspaceProvisioning.reactivate`, record `WORKSPACE_REACTIVATED`, and answer 200; THE Console SHALL show `MSG132`.
  - AC-008.3: WHEN a suspend or reactivate succeeds, THE backend SHALL queue one email to every Active Admin of the Workspace: "Your T-Solve workspace `<site>` was suspended" (or "is active again") with the time and, when the box was ticked, the reason and note; otherwise "for operational reasons"; both with how to contact T-Solve.
  - AC-008.5: IF the reason is missing, Other has no note, or the note is longer than 500 characters, THEN THE backend SHALL answer 400 on the field and change nothing.
  - AC-008.6: IF the Workspace is already in the target status or the version differs, THEN THE backend SHALL answer 409 with the current status, Operator and time, and THE Console SHALL show "This workspace was already `<suspended / reactivated>` by `<Operator>` at `<time>`." and reload the row; IF `suspend` or `reactivate` throws, THEN THE backend SHALL answer 502, record nothing as done and send no email, and THE Console SHALL show `MSG06`.
  - AC-008.7: IF queueing an email fails, THEN THE suspend or reactivate SHALL stay done, the failure SHALL be logged without addresses, and THE Console SHALL show "Done, but the company could not be emailed."

### STORY-009: Resend the first-Admin invitation (C2)
- As a Platform Operator, I want to resend the first-Admin invitation, so that a company whose email was lost does
  not stay locked out.
- Acceptance:
  - AC-009.1: WHILE no Admin of a Workspace has signed in, THE Workspace row SHALL offer "Resend invitation".
  - AC-009.2: WHEN an Operator uses it, THE backend SHALL queue the first-Admin invitation again through the platform port (see "Required from other modules"), record `INVITATION_RESENT` in the Operator Audit, and THE Console SHALL show "Invitation sent to `<email>`."
  - AC-009.3: IF an Admin of the Workspace has signed in, THEN THE backend SHALL answer 409 with `MSG140` and send nothing.

### STORY-010: Operator Audit (brief 93)
- As a Platform Operator, I want every Operator action recorded, so that high-privilege actions are traceable.
- Acceptance:
  - AC-010.1: THE backend SHALL write one Operator Audit entry for each of `SIGNUP_APPROVED`, `SIGNUP_APPROVE_FAILED`, `SIGNUP_REJECTED`, `WORKSPACE_SUSPENDED`, `WORKSPACE_REACTIVATED`, `INVITATION_RESENT`, with the Operator email, time, target (Sign-up or Workspace id with company and site name; a Sign-up's email only in masked form), reason or note, and result, in the transaction of the action's state change.
  - AC-010.2: THE Operator Audit SHALL be append-only: the database user of the application SHALL have no UPDATE or DELETE right on `operator_audit_entry`, and entries SHALL never expire.
  - AC-010.3: THE backend SHALL write no entry for sign-in, page views, or an action refused by AC-004.4 (C9).
  - AC-010.4: WHEN an Operator opens Operator Audit, THE Console SHALL list entries newest first, 20 per page like every other list, filterable by action, Operator, Workspace or Sign-up, and time range; opening it from a Workspace row SHALL prefilter that Workspace.
  - AC-010.7: IF the time range ends before it starts, or the page size is above 50, THEN THE backend SHALL answer 400 on the field and list nothing.
  - AC-010.8: WHEN `platform` calls `OperatorAuditTrail.record(actor, action, siteName, result)`, THE platform-console module SHALL append one Operator Audit entry with the actor, the action and the result as given, the site name, the Workspace id and company name when the catalog has that site name, and the time, in its own transaction on the catalog database (platform WP-11).
  - AC-010.9: IF an argument is blank or the entry cannot be written, THEN `record` SHALL throw and store nothing (platform AC-013.31) (platform WP-11).
  - AC-010.10: THE platform-console module SHALL offer the `OperatorAuditTrail` bean in the `ops` profile and in the profile that serves the Console (platform WP-11).
  - AC-010.11: THE entries of AC-010.8 SHALL be append-only as in AC-010.2 and listed by AC-010.4, with their actor in the Operator filter and their action in the action filter; the entry of AC-010.8 SHALL show the actor and the action as given (for example `ops-script:<os user>` and `suspend`) and never an email (platform WP-11).

### STORY-011: Console access and hosts (ADR-0006)
- As the T-Solve operations team, we want only Platform Operators to reach the Console and anyone to reach the
  sign-up pages, so that the platform is safe and companies can still sign up.
- Acceptance:
  - AC-011.1: THE endpoints `/api/v1/console/**` SHALL be served only on `admin.` and only to an Operator session (identity AC-001.29); every other caller SHALL get 401 or 403 `MSG08`, and an Operator session whose email left the allow-list SHALL get identity AC-001.33.
  - AC-011.2: THE endpoints `/api/v1/signups/**` SHALL be served only on the base domain, without a session, and SHALL bind no Workspace.
  - AC-011.3: WHEN a browser opens `https://tsolve.io.vn/`, THE web app SHALL show the landing page of STORY-012.
  - AC-011.4: THE Console SHALL offer no action that deletes a Workspace, changes its site name or edits an Admin, and SHALL show of the data inside a Workspace only the figures of STORY-007, with no name or email of its users except the invitation address of AC-009.2 (GBR-37, GBR-38); the backend SHALL read inside a Workspace only what those figures, STORY-008 and STORY-009 need.
  - AC-011.5: EVERY state-changing Console request SHALL carry the CSRF token of the Operator session; IF it is missing, THEN THE backend SHALL answer 403 and change nothing.
  - AC-011.6: IF a browser opens a path of the base domain other than `/`, `/signup` and its steps, THEN THE web app SHALL show the 404 page and no Workspace or Console screen.
  - AC-011.7: THE Console SHALL have a sign-in page at `/login` with one "Sign in with Google" button, which starts the sign-in of identity AC-001.28 with the kept `returnTo`; WHERE the address has `error=MSG135` or `error=MSG06` (identity AC-001.30, AC-001.31), it SHALL show that message, and nothing for any other code.
  - AC-011.8: WHEN any Console request answers 401, THE web app SHALL open `/login` with the current page as `returnTo`, and with `error=MSG135` when that is the answer's code (identity AC-001.33).
  - AC-011.9: THE Console menu SHALL offer "Sign out", which ends the Operator session (identity AC-002.1) and loads the sign-out address of the answer, or opens `/login` when there is none.
  - AC-011.10: THE Console menu SHALL offer "Platform status" (the Grafana path `/d/tsolve-platform`) and "Alerts" (`/alerting/list`), on the Grafana of `GRAFANA_TENANT_DASHBOARD_URL`, each opened in a new tab.
  - AC-011.11: IF `GRAFANA_TENANT_DASHBOARD_URL` gives no usable address (AC-007.10), THEN THE Console menu SHALL show neither link.

### STORY-012: Landing page on the base domain (KAN-589)
As the lead of an IT support team, I want a page that shows what T-Solve does before I sign up, so that I can decide to create a Workspace for my company.

- Acceptance criteria:
  - AC-012.1: WHEN the landing page opens, THE first screen SHALL show the headline "The service manual your team writes by closing tickets.", the line "T-Solve turns resolved tickets into reviewed Solutions your team finds on the next ticket.", a "Work email" field and the action "Create your workspace".
  - AC-012.2: WHEN the visitor submits a landing-page email field holding one valid email address, THE web app SHALL open the email step `/signup` with that address filled in (trimmed, lower case).
  - AC-012.3: IF the submitted value is empty or not one valid email address, THEN THE field SHALL show "Enter a valid email address, like name@company.com." and THE page SHALL stay; the free-mail refusal stays with the email step (AC-001.4).
  - AC-012.4: THE page SHALL explain the loop in four chapters, in this order: the Solution written in the ticket tracker when the ticket is resolved (Solution Form, Rewrite with AI, Finish); the review by a Project Manager, stating that an unreviewed Solution never appears in search, the chatbot or a ticket; finding Solutions by search and asking the Knowledge Chatbot, whose answers cite only sources the asker may read; and the suggestion on the next ticket with "Solved" and "Not solved".
  - AC-012.5: THE page SHALL speak of "your ticket tracker" and name Jira Cloud only as the tracker available now; it SHALL name no other tracker and show no prices, customers, usage numbers or test results.
  - AC-012.6: EVERY figure drawn with sample data SHALL carry the label "Demo data", or "Illustration" for a figure with no data, in its caption.
  - AC-012.7: THE running header and the closing section SHALL each offer "Create your workspace" leading to `/signup`, and the header's chapter links SHALL scroll to their chapter.

### STORY-013: Progress and errors of a new company site (KAN-725)
- As a Platform Operator, I want to see how far the creation of a new company site is and what went wrong, so that I act
  on a problem before the company finds it.
- Screens: the Sign-ups screen (current step, result panel). There is no per-Workspace page, and no email or alert goes
  to Operators.
- Step names are those of platform AC-013.32. The failure sentences and next actions (no other text is shown):

| Reason (platform AC-013.33) | Sentence | What to do next |
|---|---|---|
| `DATABASE_CREATE` | The database could not be created. | Ask the operations team to check the database server, then approve again. |
| `DATABASE_WRITE` | The database could not be written. | Ask the operations team to check the database server, then approve again. |
| `KEYCLOAK_NO_ANSWER` | Keycloak did not answer. | Check that Keycloak is running, then approve again. |
| `REFUSED` | the message of AC-004.6 | Reject the Sign-up with the reason. |
| timeout (AC-004.7) | Creation did not finish in time. | Approve again. |
| `UNEXPECTED` | Unexpected error. | Approve again. If it fails again, send the reference id to the operations team. |

- Where parts were left behind (AC-013.8), the next action is "Ask the operations team to clean up." instead.
- Acceptance:
  - AC-013.1: WHILE a Sign-up is PROVISIONING, THE Console SHALL show under "Being approved by `<Operator>`" the step running now ("Step: `<step name>`"), to every Operator and after a page reload.
  - AC-013.2: WHILE a listed Sign-up is PROVISIONING or an approve request of the page is open, THE Console SHALL read the open Sign-ups again every `CONSOLE_PROGRESS_POLL_SECONDS` (default 3) while the tab is visible, and not otherwise.
  - AC-013.3: WHEN an approval starts, THE backend SHALL record one attempt (reference id, Operator, start time) and each step when it starts and when it ends (and, for a field refusal, the refused field with its error code, or its sentence where it has no code), each saved at once, and SHALL keep every attempt and its steps forever.
  - AC-013.4: IF saving a progress record fails, THEN THE backend SHALL continue the creation with the same result and log the failure with the reference id only.
  - AC-013.5: WHEN an approve request ends, in success or failure, THE Console SHALL open a result panel with the result, every step reached (name; Done, Failed or Not finished; start time; duration), the reference id and, after success, the site address as a link.
  - AC-013.6: WHEN an Operator chooses "Progress" on a Sign-up, in either tab, THE Console SHALL show every attempt of it in the form of AC-013.5, newest first, or "No recorded attempts." when there is none.
  - AC-013.7: IF an attempt failed, THEN THE Console SHALL show the failed step, the sentence and the next action of the table above and the reference id, and SHALL show no raw error text, exception name, email address or connection detail.
  - AC-013.8: IF the undo of a failed creation also failed, THEN THE Console SHALL show "Some parts could not be removed. Ask the operations team to clean up." and SHALL NOT show "Nothing was kept".
  - AC-013.9: WHEN the timeout check of AC-004.7 settles a Sign-up, THE backend SHALL end its unfinished attempt as Succeeded (moved to APPROVED) or Failed with "Creation did not finish in time." (moved back to PENDING_APPROVAL); a Sign-up left in PROVISIONING keeps its attempt "Not finished".
  - AC-013.10: IF queueing the invitation fails, THEN THE attempt SHALL still read Succeeded, with the step "Invitation email" Failed and the next action "Use Resend invitation on the Workspace."
  - AC-013.11: THE Console SHALL offer "Open logs" on each attempt and each step, opening in a new tab the Grafana log view of platform AC-013.37 filtered to the reference id, and for a step also to the time of that step.
  - AC-013.12: IF there is no usable Grafana address (AC-007.10) or the attempt is older than `CONSOLE_LOG_RETENTION_DAYS` (default 15), THEN THE Console SHALL show no "Open logs" link, and for an old attempt SHALL say "Log lines are kept 15 days." with the configured number.
  - AC-013.13: WHILE a progress panel is open and its latest attempt is running, THE Console SHALL read the progress again every `CONSOLE_PROGRESS_POLL_SECONDS` (AC-013.2), and SHALL stop when the attempt has ended or the panel is closed.

## Out of Scope
- For KAN-725: emails or alerts to Operators; a page per Workspace; a log viewer in the Console; buttons that retry one
  step or clean up a Workspace.
- An Operator form that creates a Workspace directly (the ops script remains, platform STORY-013).
- A product landing page on `tsolve.io.vn/`; a CAPTCHA anywhere but the code request; Google sign-in during sign-up (the email code proves the email).
- Turning workers, AI or job limits on or off per Workspace (only suspend / reactivate); deleting or exporting a
  Workspace; changing a site name; editing Admins.
- "Another Operator is viewing" presence; automatic retry of a failed approval.
- The metrics themselves, the Grafana dashboard, alerts and restores (`platform`, brief 90–92).
- Plans, billing and usage limits (brief Out of Scope).
- Cut by C16 for a later version: a CAPTCHA (Cloudflare Turnstile) on the code request; masking a rejected or
  replaced Sign-up's email after 90 days; CSV export of the Operator Audit; an entry in the Workspace's own Audit Log
  when T-Solve suspends or reactivates it.
- Sign-in for companies whose email is not on Google Workspace, such as Microsoft 365 (C15): proposed to the PO
  under "Required from other modules".

## Interface Contracts

### Exposed by this module

**REST — base domain, no session (`/api/v1/signups`)**

| Endpoint | Answer |
|----------|--------|
| `POST /codes` `{email}` | 202 `{attemptId, maskedEmail}` · 400 · 422 · 429 (AC-001.1–AC-001.5) |
| `GET /email-checks?email=` | 200 `{freeMail, mxNotGoogle}` · 429 (AC-001.4, AC-001.14, AC-001.19) |
| `POST /codes/verify` `{attemptId, code}` | 200 `{verificationToken}` or `{existingWorkspaceSite}` · 422 (AC-001.6–AC-001.8, AC-001.12) |
| `GET /links/<token>` | 302 to `/signup/company#token=<verification token>` when valid (AC-001.9), else to `/signup/link?reason=expired\|used\|replaced\|locked\|unknown&email=<masked email>` (AC-001.10); the token travels in the fragment so that no log or `Referer` holds it, and the page moves it to `sessionStorage` and clears it from the address |
| `GET /attempts/<attemptId>` | 200 `{verified, verificationToken}` (AC-001.11) |
| `GET /site-names/<name>` with the verification token | 200 `{available, code, suggestions}` · 401 · 429 (AC-002.2–AC-002.4) |
| `POST /` `{verificationToken, companyName, siteName}` | 201 · 401 · 409 (AC-002.7–AC-002.12) |

**REST — `admin.`, Operator session (`/api/v1/console`)**

| Endpoint | Answer |
|----------|--------|
| `GET /overview` | counts (STORY-006), with `signupsNeedAction` and the Grafana addresses `platformStatusUrl` and `alertsUrl`, null without a usable Grafana address (AC-006.1, AC-011.10, AC-011.11) |
| `GET /workspaces` | rows with load, flags, reasons, `loadAvailable` (STORY-007); a flag kind is `FAILING`, `HEAVY`, `UNKNOWN` or `JIRA_NOT_CONNECTED`, and the `health` filter takes these and `NONE`; each row also carries the setup stage and creation time, the last sign-in, the 7-day number, and successful and failed AI calls (AC-007.1, AC-007.13) |
| `POST /workspaces/<id>/suspend` · `/reactivate` `{reasonCode, note, shareReason, version}` | 200 · 400 · 409 · 502 (STORY-008) |
| `POST /workspaces/<id>/invitation` | 200 · 404 · 409 `MSG140` or `MSG06` · 502 `MSG06` (STORY-009) — 404 unknown Workspace id; 409 `MSG140` an Admin has signed in; 409 `MSG06` no first Admin recorded; 502 `MSG06` the invitation could not be queued or the identity read failed (no audit entry, nothing sent) |
| `GET /signups?status=` | Sign-ups, each open one with its mark and failed step (AC-004.1, AC-004.11, AC-004.12) |
| `POST /signups/<id>/approve` `{version}` · `/reject` `{reason, version}` | 200 · 400 · 404 · 409 · 502 (STORY-004, STORY-005) — 400 also on approve without a version; 404 `MSG04` unknown Sign-up id (both routes); 409 `params.status` is `PENDING_APPROVAL`, `PROVISIONING`, `APPROVED`, `REJECTED` or `REPLACED`, and `params.operator` is "Unknown operator" when no Operator is recorded (AC-004.4); 502 (approve) `params.step` is `0` to `6` or `unknown` (`timeout` appears only in the Operator Audit), and a field refusal also names the field and its message (AC-004.6) |
| `GET /audit` | entries (STORY-010) |
| `GET /signups/<id>/progress` | the attempts with their steps, a field refusal's field and code or sentence, log links and, after success, the site address (AC-013.5–AC-013.12) · 404 |

**Added to existing answers (KAN-725):** `GET /signups` rows carry `currentStep` (number, null unless PROVISIONING);
`GET /overview` carries `progressPollSeconds`; the 502 of approve carries `params.cleanupNeeded`. The approve request
stays synchronous.

**Tables (catalog database):** `workspace_signup` (status, version, company name, site name, email, Google domain,
`mx_not_google`, Operator, times, reason, Workspace id; partial unique indexes on lower site name and Google domain
where status is PENDING_APPROVAL or PROVISIONING), `signup_email_code` (attempt id, email, code hash, link-token hash,
tries, created, expires, consumed, replaced), `operator_audit_entry` (append-only).

**Configuration:** `SIGNUP_FREE_EMAIL_DOMAINS`, `SIGNUP_CODE_TTL_MINUTES` (10), `SIGNUP_CODE_MAX_ATTEMPTS` (5),
`SIGNUP_CODE_RESEND_SECONDS` (60), `SIGNUP_CODE_MAX_PER_EMAIL_HOUR` (5), `SIGNUP_CODE_MAX_PER_IP_HOUR` (10), `SIGNUP_EMAIL_CHECK_MAX_PER_IP_MINUTE` (30),
`SIGNUP_VERIFIED_MINUTES` (30), `SIGNUP_SITE_CHECK_MAX_PER_TOKEN_MINUTE` (30), `SIGNUP_PROVISIONING_TIMEOUT_MINUTES` (10),
`CONSOLE_FAILING_ERROR_RATE` (0.05), `CONSOLE_FAILING_MIN_REQUESTS` (20), `CONSOLE_STALE_SYNC_HOURS` (24), `CONSOLE_HEAVY_RPM` (300),
`CONSOLE_HEAVY_JOBS_WAITING` (100), `CONSOLE_REFRESH_SECONDS` (30), `GRAFANA_TENANT_DASHBOARD_URL`
(`https://grafana.<base>/d/tenant-load?var-workspace={siteName}`; renamed from `CONSOLE_GRAFANA_TENANT_URL`, platform WP-11),
`CONSOLE_PROMETHEUS_URL`, `CONSOLE_PROGRESS_POLL_SECONDS` (3), `CONSOLE_LOG_RETENTION_DAYS` (15); web app: `VITE_BASE_DOMAIN` (default `tsolve.io.vn`; `tsolve.localhost` in development), the host whose pages are the sign-up (AC-011.3, AC-011.6).

**Port implemented for `platform` (WP-11):** `OperatorAuditTrail.record(actor, action, siteName, result)`, declared in
`vn.tsolve.platform.service`; the actor is `ops-script:<os user>`, the action is the ops command name, the result is
`DONE`, `REFUSED: <rule>` or `FAILED: <step>`; a failure reaches the caller as an exception (AC-010.8–AC-010.10).

**Messages:** existing `MSG01`, `MSG08`, `MSG125`, `MSG126`, `MSG128`–`MSG132`, `MSG138`–`MSG140`, `MSG150`, `MSG155`, `MSG04`; new
texts are quoted in the criteria. No longer used by the Console: `MSG133`, `MSG134`, `MSG136`, `MSG137`.

### Required from other modules
- `platform` (Trần Trung Hiếu, WP-11):
  - `WorkspaceProvisioning.create(siteName, adminEmail, googleDomain, companyName)` — the company name is stored with
    the Workspace; refusals as `BusinessRuleException` with the field (site name, Google domain, email) so that
    AC-004.6 can tell which one is taken;
  - `suspend(siteName)` / `reactivate(siteName)` as today; the reason stays in this module's Operator Audit;
  - a port to queue the first-Admin invitation again and to tell whether an Admin has signed in (AC-009.1–AC-009.3);
  - Prometheus metrics per Workspace for every load column of AC-007.1 (label `workspace` = site name), the Grafana
    "Tenant load" dashboard taking the site name (`var-workspace`);
  - Caddy and `HostClassifier` serving the base domain (`/api/*` to the backend, the rest to the web app);
  - a new Workspace site reachable at once after `create` (wildcard certificate or on-demand TLS; a wildcard also keeps
    site names out of Certificate Transparency logs);
  - `WorkspaceCatalog` able to count Workspaces by status and list them with company name.
  - `WorkspaceSummary.createdAt`, the Workspace's creation time (platform AC-004.30, AC-007.13);
  - the metric `tsolve_jira_connected{workspace}` in the platform's metric table (identity AC-013.26).
  - for KAN-725: step names, progress reporting, the failed-undo report, the log lines and the log view (platform
    AC-013.32–AC-013.37).
- `identity` (Phạm Tùng Dương): add `/api/v1/console/**` to the Console list of AC-001.29; a port giving the number
  of Active Accounts of a Workspace and its Active Admins' emails (AC-007.1, AC-008.3); through `WorkspaceAccountReader`,
  the latest sign-in time and the number of Accounts signed in since a given moment (identity AC-001.85, AC-001.86),
  and the Jira connection signal (identity AC-013.26, AC-013.27).
- `worker` (Phạm Tùng Dương): `EmailOutbox.queuePlatform` stores a platform email with no Workspace bound (AC-003.1;
  worker AC-004.13, 08/12).
- `fe-foundation`: the route tree of the base domain (`features/signup`); the page shown to users of a Suspended
  Workspace (`MSG150`, C11 / Q5d).
- `jira-app` (Đặng Tấn Bình): the Issue Panel shows `MSG150` for a Suspended Workspace.
- PO, proposal for a later version (C15): sign-in with Microsoft Entra ID next to Google, so that companies on
  Microsoft 365 (for example `fpt.com`, `fpt.com.vn`) can use T-Solve; it changes ADR-0003, `identity` and the
  Workspace creation of `platform`.
- Glossary (PO): add **Sign-up** ("a company's request for a Workspace, waiting for a Platform Operator's
  approval") and **Operator Audit**.

## Definition of Done
- [ ] Every acceptance criterion has a test whose name cites its AC id; `sdd.ts trace platform-console` passes
- [ ] Backend `mvn verify` passes, with integration tests on the catalog database for holds, replacement, locking and
      the append-only audit
- [ ] Frontend checks pass; screen tests with MSW cover the sign-up steps and every Console screen
- [ ] No email address, code or token appears in a log line or error body (AC tests assert it)
