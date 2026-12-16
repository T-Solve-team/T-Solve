---
module: platform-console
feature: signup-screens
task: 12
verdict: fail
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
---

# Review: platform-console — Task 12: Sign-up screens on the base domain

## Summary
Code: squash commit `6b547628` (#581, KAN-536): `features/signup` (routes, `EmailPage`, `CodePage`, `CompanyPage`,
`DonePage`, `LinkPage`, `SiteNameStatus`, `ExistingWorkspace`, `suggestSiteName`, `signupSession`, texts, MSW
handlers), `app/router` (`isBaseDomainHost`, base-domain tree with `/` → `/signup` and a 404 for other paths),
`shared/config/env.ts` (`VITE_BASE_DOMAIN`), OpenAPI `signup` tag. The backend (Tasks 9–10) does not exist yet,
so the pages were judged against the contract. Most of STORY-001/002 is done well:
- the masked email, the six-box code with paste and auto-verify, the resend countdown and the 3-second poll
  that moves on when the email is verified elsewhere;
- every refusal text, the existing-Workspace page, and the link result page per reason;
- the token taken from the `#token=` fragment into `sessionStorage` and cleared from the address;
- the suggested site name until edited, the 300 ms live check with preview and suggestions, "Checking…" through
  a 429, and the values kept on 409.

Verdict **fail** on AC-001.14. The Google Workspace warning must come "before any code is sent", but the page only
shows it if the visitor leaves the field and waits; typing the email and clicking "Send code" (or pressing Enter)
sends the code with no warning.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | AC-001.14 race (issue 1); the rest of STORY-001/002's screen criteria work |
| Completeness | pass | Every screen criterion has a test; AC-001.2, AC-002.8, AC-002.11 are backend-only (Tasks 9–10) |
| Correctness | fail | 58/58 tests pass, typecheck and lint pass, but the AC-001.14 test only covers the leave-and-wait path, so the defect passes CI |
| Integration | pass | Generated client (`useCheckSignupEmail`, `useRequestSignupCode`, `useVerifySignupCode`, `useGetSignupAttempt`, `useCheckSignupSiteName`, `useSubmitSignup`); `X-Signup-Token` header from `sessionStorage` (design); `params.reason` / `params.retryAfterSeconds` as the contract's `signup` tag says; base-domain routing AC-011.3/011.6 tested (`EmailPage.test.tsx:22`) |

### Stage 1 — spec compliance (screen side)
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-001.1 | PASS | `EmailPage.test.tsx:22` |
| 2 | AC-001.2 | out of scope | backend |
| 3 | AC-001.3 | PASS | `rules.email()`; server field error `EmailPage.test.tsx:69` |
| 4 | AC-001.4 | PASS | refusal on blur, Send disabled; server 422 `EmailPage.test.tsx:37` |
| 5 | AC-001.5 | PASS | `TEXTS.tooMany`; `EmailPage.test.tsx:69`, `CodePage.test.tsx:74` |
| 6 | AC-001.6–001.8 | PASS | `CodePage.test.tsx:32,38` |
| 7 | AC-001.9 | PASS | `CompanyPage.tsx:20-36`; `CompanyPage.test.tsx:35` |
| 8 | AC-001.10 | PASS | `LinkPage.tsx`; `LinkPage.test.tsx:20,41` |
| 9 | AC-001.11 | PASS | `CodePage.tsx:45-60`; `CodePage.test.tsx:55` |
| 10 | AC-001.12 | PASS | `ExistingWorkspace.tsx`; `CodePage.test.tsx:55` |
| 11 | AC-001.13 | PASS | `Input.OTP`, `ResendButton`; `CodePage.test.tsx:32,74` |
| 12 | AC-001.14 | MISSING (partly) | warning only after blur + check answer; not before a direct submit (issue 1) |
| 13 | AC-001.19 | PASS | 429 of the check → no warning, code can be asked; `EmailPage.test.tsx:69` |
| 14 | AC-001.15 | PASS (screen) | `TEXTS.timeLeft`; `CompanyPage.test.tsx:35` |
| 15 | AC-002.1 | PASS | `suggestSiteName.ts`; `suggestSiteName.test.ts`, `CompanyPage.test.tsx:35` |
| 16 | AC-002.2–002.4 | PASS | `SiteNameStatus.tsx`, `useDebounced`; `CompanyPage.test.tsx:35,52,135` |
| 17 | AC-002.5–002.7 | PASS | `CompanyPage.test.tsx:70,89` |
| 18 | AC-002.8, 002.11 | out of scope | backend |
| 19 | AC-002.9, 002.10, 002.12, 002.13 | PASS | `CompanyPage.test.tsx:89,135`; `LinkPage.test.tsx:41` |

## Traceability

```
$ bun harnessclaude/hooks/sdd.ts trace platform-console STORY-001 STORY-002
  ✓ AC-001.1  signup/pages/EmailPage.test.tsx
  ✗ AC-001.2  no test under this module's paths
  ✓ AC-001.3  signup/pages/EmailPage.test.tsx
  ✓ AC-001.4  signup/pages/EmailPage.test.tsx
  ✓ AC-001.5  signup/pages/CodePage.test.tsx, signup/pages/EmailPage.test.tsx
  ✓ AC-001.6  signup/pages/CodePage.test.tsx
  ✓ AC-001.7  signup/pages/CodePage.test.tsx
  ✓ AC-001.8  signup/pages/CodePage.test.tsx
  ✓ AC-001.9  signup/pages/CompanyPage.test.tsx
  ✓ AC-001.10  signup/pages/LinkPage.test.tsx
  ✓ AC-001.11  signup/pages/CodePage.test.tsx
  ✓ AC-001.12  signup/pages/CodePage.test.tsx
  ✓ AC-001.13  signup/pages/CodePage.test.tsx
  ✓ AC-001.14  signup/pages/EmailPage.test.tsx
  ✓ AC-001.19  signup/pages/EmailPage.test.tsx
  ✓ AC-001.15  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.1  signup/pages/CompanyPage.test.tsx, signup/lib/suggestSiteName.test.ts
  ✓ AC-002.2  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.3  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.4  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.5  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.6  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.7  signup/pages/CompanyPage.test.tsx
  ✗ AC-002.8  no test under this module's paths
  ✓ AC-002.9  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.10  signup/pages/CompanyPage.test.tsx
  ✗ AC-002.11  no test under this module's paths
  ✓ AC-002.12  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.13  signup/pages/CompanyPage.test.tsx, signup/pages/LinkPage.test.tsx
trace platform-console (STORY-001, STORY-002): 26/29 acceptance criteria have a test   (exit 1)
```


AC-001.2, AC-002.8 and AC-002.11 are backend-only (Tasks 9–10) and out of scope for these screens.

## Issues
1. **[Major — blocks] AC-001.14: the code can be sent before the Google Workspace warning is shown.**
   `frontend/src/features/signup/pages/EmailPage.tsx:32-39` starts the email check only on blur (`:77`), and
   `send` (`:41-60`) requests the code at once, without waiting for the check or asking whether the warning was
   accepted. "Send code" is replaced by the warning (`:80-100`) only once the check has answered. So:
   (a) typing `lan@fpt.com` and clicking "Send code" blurs the field and submits in the same gesture. Both requests
   leave together and `onSuccess` goes to `/signup/code` whatever the check says;
   (b) pressing Enter in the field submits with no blur, so there is no check at all.
   Spec: "THE page SHALL show, before any code is sent, the warning … with the buttons 'Continue anyway' and
   'Change the email'". Expected: no code request for a not-on-Google email until "Continue anyway". Actual: the
   warning is skipped on the most common path. The test `EmailPage.test.tsx:57-67` always calls `user.tab()` and
   waits for the warning, so it never tries this path.
   Fix: in `send`, run or await the check for the submitted address first (for example
   `queryClient.fetchQuery(getCheckSignupEmailQueryOptions({ email }))`). If it is free mail, show the refusal; if it is
   `mxNotGoogle` and not `accepted`, show the warning and stop. Only then call `request.mutate`. A 429 of the check
   still lets the code go (AC-001.19). Add an `AC-001.14` test that types a non-Google email and clicks "Send code"
   (and one that presses Enter) and expects the warning and no `POST /codes`.

Informational (does not block):
- `pages/CompanyPage.tsx:52-55` + `pages/EmailPage.tsx:65` — AC-002.9 "return to the email step with the email
  filled in" holds only in the tab that asked for the code. A visitor who came through the Verify link on another
  device has no `signup.email` in that tab's `sessionStorage`, so the field is empty. Fix (optional): keep the
  email when the link is used (the backend could return it masked, or the page could ask again with a note).
- `components/SiteNameStatus.tsx:38` — a site-name check that fails with anything other than 401 or 429 (for example a 500)
  leaves "Checking…" on screen for good, because there is no data and no retry. Fix: show MSG06 when
  `check.isError` and the status is not 429.
- `pages/CodePage.tsx:18` — the resend countdown is fixed at 60 s while the backend reads
  `SIGNUP_CODE_RESEND_SECONDS` (NFR 5: tunable without code change); likewise "You have 30 minutes" (`lib/texts.ts:12`)
  against `SIGNUP_VERIFIED_MINUTES`. The backend's 429 still protects, but the screen can mislead if ops change them.
  Fix: return the seconds and minutes in `SignupCodeSent` / `SignupVerified`.
- `components/ExistingWorkspace.tsx:9` — `href={site}` trusts the server's "site address". Fine while the contract
  gives a full `https://` URL; documenting that in `SignupVerified.existingWorkspaceSite` would make it binding.
- Process: the PR also changed `src/app/router/*`, `src/shared/config/env.ts`, `src/shared/messages/catalog.ts` and
  `src/test/guidelines.test.ts`. Rule 10 of `frontend/AGENTS.md` wants the FE Lead's review for these; noted only.

## Assumptions made
- "Before any code is sent" (AC-001.14) covers every way to submit the email step, not only the
  leave-the-field-then-wait path the test uses.
- I could not run a scratch probe of the race: Vitest would not load a test file from outside `frontend/`, and no file
  could be added to the repo. Issue 1 comes from reading `EmailPage.tsx`.

## Test Report
`task-12-signup-screens-test-report.md`: typecheck pass, lint pass, 58/58 tests pass. Every `features/signup` file
except `mocks/handlers.ts` (92.95 % statements) is fully covered. Trace STORY-001/002: 26/29, and the three ✗ are backend-only.
