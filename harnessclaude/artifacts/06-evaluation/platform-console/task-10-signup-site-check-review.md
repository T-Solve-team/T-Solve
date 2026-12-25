---
module: platform-console
feature: signup-site-check
task: 10
verdict: pass
attempt: 1
date: 2026-12-21
reviewer: tsolve-code-reviewer (KAN-590 Task 10a, PR #632, HEAD ce9743640, Opus)
---

# Review: platform-console — Task 10a: sign-up site-name check

## Summary
Verdict APPROVE: 0 blockers, 2 should, 5 nits. Reviewed range `origin/main...ce9743640` (17 files, +477/-8) against spec AC-002.2 to AC-002.4 and NFR 4. All AC in scope are covered (AC-002.8 and AC-002.11 belong to Task 10b).

## Criteria
- AC-002.2 (backend `GET /site-names/<n>` answers `{available, code, suggestions}`): PASS. Covered by SignupSiteCheckIT test 1.
- AC-002.3 (MSG126 rule break, MSG139 reserved, MSG125 with up to 3 free suggestions for a Workspace or an open Sign-up): PASS. Covered by SignupSiteCheckIT tests 1 and 2 and SiteNameSuggesterTest. REJECTED, REPLACED and APPROVED Sign-ups do not hold the name.
- AC-002.4 (no valid token gives 401 and nothing is checked; 30 per 60 s sliding window per token gives 429 with Retry-After): PASS. Covered by SignupSiteCheckIT test 3 and SignupRateLimiterIT against real Redis.
- NFR 4 (no token in logs, keys or responses): PASS. The token comes in a header, the limiter key is the SHA-256 of the token, and the 401 body holds only `reason`.

## Concerns checked
- Enumeration: a Workspace name and an open Sign-up name give the same answer apart from the suggestions.
- Token: HMAC-SHA256 output, so the unkeyed hash is safe as a Redis key and DB lookup. No logging on this path.
- Limiter: called only after the token check.
- SiteNameRule move: regex and reserved list copied exactly; WorkspaceRulesTest 50/0.
- Contract: `tsolve-api.yaml` matches the controller and the DTO.

## Findings
1. should (fixed after review in `9855a547b`, index changeset C006): `hasLiveToken` filtered on `verification_token_hash`, which had no index.
2. should (fixed after review in `ba6c99263`): the year-from-`Asia/Ho_Chi_Minh` decision had no test. Added the Vietnam-year case.
3. nit (fixed in `ba6c99263`): expiry boundary `verified_until == now` now answers 401.
4. nit (open): `SignupCodeConfig` builds a second `WorkspaceSignupRepository` bean instead of injecting the registered one. Harmless, the class is stateless.
5. nit (open): `@Size(max = 100)` on the site-name path gives a 400 that is not in the contract. The page caps input at 63.
6. nit (open): the limiter mock in SignupSiteCheckIT matches on the method name and its comment is out of date.
7. nit (open): the record `SiteNameAnswer` differs from its schema name `SignupSiteNameCheck`.

## Test Report
CI on PR #632: all backend jobs pass; frontend jobs skipped. Local runs: SiteNameSuggesterTest 1/0, WorkspaceRulesTest 50/0, SignupLogPrivacyTest 4/0, SignupRateLimiterIT 4/0, SignupSiteCheckIT 3/0.
