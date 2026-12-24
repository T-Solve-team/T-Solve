# platform-console Task 9: Sign-up email code, link, MX (KAN-586)

Story: STORY-001. Branch: `feat/KAN-586-platform-console-signup-email-code`. Done for Hiếu; reviewer Bình. Code by
Codex (gpt-6.3-astra, high), reviewed by Claude.

## Done
- Base domain, no session (`/api/v1/signups`), contract as in `frontend/openapi/tsolve-api.yaml` (unchanged):
  `GET /email-checks`, `POST /codes`, `POST /codes/verify`, `GET /links/{token}`, `GET /attempts/{attemptId}`.
- Code (6 digits) and link token (256-bit) stored as SHA-256 hashes, compared with `MessageDigest.isEqual`; a new
  code marks the email's earlier SENT codes REPLACED; 5th wrong code locks (AC-001.7).
- Verification token = `base64url(HMAC-SHA256(SIGNUP_TOKEN_SECRET, attemptId + ":" + verifiedUntil))`, its SHA-256 in
  `signup_email_code.verification_token_hash`; the link device and the polling device get the same token (E14).
- Redis sliding window (`SignupRateLimiter`, Lua, keys `signup:rl:<kind>:<key>`, email keys hashed): resend 60 s,
  5 / h / email, 10 / h / IP, 30 / min / IP for email checks; 429 with `Retry-After` and `params.retryAfterSeconds`.
- MX via JDK JNDI DNS, 3 s bound on the whole lookup; failure = `mxNotGoogle: true`; stored on the attempt.
- Worker: `EmailOutboxService.queuePlatform` (worker AC-004.13), jobs changeset `002-platform-email` drops NOT NULL on
  `email_outbox.workspace_id`; the dispatcher skips the Workspace check for such rows.
- `SignupCodeCleanupJob` hourly (`SIGNUP_CLEANUP_INTERVAL`), deletes 24 h after a code stops being valid.
- Wrong-host refusal no longer echoes the URL (BUG-519); a null code cannot take the link path (BUG-520).

## Gaps for later tasks
- Code email is a plain English stand-in (`SignupCodeEmail`); Task 11 replaces it.
- `SIGNUP_TOKEN_SECRET` is required wherever the catalog is configured: the backend refuses to start without it.
  Staging `.env` must set it (`openssl rand -hex 32`) before the next deploy.

## Verification
19/12, local (Docker Desktop off, so no IT locally; ITs run on the PR's CI):
- `mvn -q spotless:check test -Dtest=vn.tsolve.console.**.*Test,vn.tsolve.worker.**.*Test`: exit 0, 218 tests, 0
  failures, 0 errors.
- `sdd.ts trace platform-console STORY-001`: 16/16 acceptance criteria have a test.

## Hand-off (Tasks 10, 11, 12)
1. Paths: `POST /api/v1/signups/codes {email}` → 202 `{attemptId, maskedEmail}` · 400 · 422 `reason FREE_MAIL` · 429 `Retry-After`; `GET /email-checks?email=` → `{freeMail, mxNotGoogle}` · 429.
2. `POST /codes/verify {attemptId, code}` → 200 `{verificationToken}` or `{existingWorkspaceSite}`; 422 `params.reason` WRONG_CODE (+`triesLeft`) · LOCKED · EXPIRED · USED · REPLACED.
3. `GET /links/{token}` → 302 `/signup/company#token=<t>` or `/signup/link?reason=expired|used|replaced|locked|unknown&email=<masked>`; `GET /attempts/{id}` → `{verified, verificationToken, existingWorkspaceSite}`, unknown id = `{verified:false}`.
4. Task 10: send the token as `X-Signup-Token`; accept it by `SHA-256(token)` = `verification_token_hash` on a VERIFIED row with `verified_until` > now, then set the row CONSUMED; reuse `SignupRateLimiter.reserve(new Window("token", hash, 1 min, SIGNUP_SITE_CHECK_MAX_PER_TOKEN_MINUTE))` for AC-002.4; `mx_not_google` is on the row.
5. Task 11: replace `SignupCodeEmail` and send through `EmailOutboxService.queuePlatform` (no Workspace bound, else it throws); Task 12: screens use the generated client of the endpoints above (contract unchanged).
