---
module: tracker
feature: pr-525-dismiss-comment-failure
task: KAN-544
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: tsolve-reviewer
---

# Review: tracker — KAN-544: dismissDuplicate catches only Jira exceptions

## Summary
Verdict: APPROVE (no blocking finding; 3 informational). `dismissDuplicate` now catches `JiraRejectedException` (JIRA_REFUSED, ACTION_FAILED `JIRA_REFUSED_<status>`) and `JiraUnavailableException` (JIRA_UNAVAILABLE). Any other exception propagates. `recordDuplicateActionFailed` is best-effort. The change mirrors the existing `confirmDuplicate` catch pattern in the same class (IssueAssistActionsImpl.java:172-203). Files: IssueAssistActionsImpl.java plus two unit test classes. Scope is clean.

Not re-run by me: the card gives unit 4454 and IssueAssist*IT 7 pass. I ran no Maven.

## Criteria
| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | See Q1 to Q3 below |
| Completeness | pass | AC-020.2 and AC-020.3 each have tests. |
| Correctness | pass | Tests reviewed by reading. The developer's run is the evidence. |
| Integration | pass | The triage caller maps JIRA_REFUSED and JIRA_UNAVAILABLE to the same 502 MSG06 (IssueAssistServiceImpl.java:208-210), so the user-visible answer is unchanged. |

## Answers to the questions
**Q1. Does the spec allow JIRA_REFUSED for a refusal on the dismiss comment?** Yes. It does not forbid it, and no criterion says otherwise.
- AC-020.2 (spec.md:263) covers only success: "WHEN triage calls `IssueAssistActions.dismissDuplicate(issueKey)`, the stored Confidence reaches the Project's threshold and the issue has no label `tsolve-asked` (AC-011.8), THE tracker SHALL post the Automatic comment as in STORY-016 and start the countdown."
- AC-020.3 (spec.md:264) is the nearest failure rule: "IF the Duplicate link type does not exist on the site or Jira refuses the link, THEN THE tracker SHALL return an error that triage shows, and add the reason to the timeline." It is written for the link, not the comment. Read by analogy, a refusal gives an error plus a timeline reason, and the new code does both.
- There is no tracker `design.md`, only `module.md`, which has no match for dismiss or refus. The only contract text is the Javadoc of `IssueAssistActions.dismissDuplicate` (IssueAssistActions.java:24-31): "IssueAssistActionException when ... posting the Automatic comment fails". Both failures still satisfy it.
- Judgment call, see Assumptions: "Jira refused the comment gives JIRA_REFUSED" is not stated in the spec. It follows the confirm path, which uses `Failure.JIRA_REFUSED` and `IssueAssistReasons` (lines 29 and 42), which already renders `JIRA_REFUSED_<status>`.

**Q2. Other exception types that mean "Jira unavailable" or "no Jira account", now uncaught?** None found in production code.
- No production class implements `AutomaticCommentPoster`. Grep finds only the interface, `IssueAssistPorts`, and `IssueAssistActions`. With no bean, `IssueAssistPorts.postAutomaticComment` just logs (IssueAssistPorts.java:73-80). So no 500 is possible today.
- The nearest real poster, `SuggestionCommentServiceImpl.post` (a different signature, 3 arguments), shows how the future one will behave:
  - Without a Jira account it logs and returns (line 36-40). It does not throw.
  - `JiraRejectedException` is swallowed with a return. `JiraUnavailableException` is rethrown.
  - Its only other exceptions would be DB errors from `markCommented`.
- `JiraClient.call` (JiraClient.java:673-689) turns `RestClientResponseException`, `RestClientException` and `IllegalArgumentException` into the two Jira exceptions. Several `JiraClient` methods validate and throw a bare `IllegalArgumentException` on blank input (lines 110, 113, 347 and so on) before `call`. Those are programmer errors, not Jira availability, so a 500 is right.
- Consequence for the future poster: it must throw `JiraUnavailableException` or `JiraRejectedException` and must not throw a "no account" exception of its own. If it ever does, dismiss will answer 500 and write no ACTION_FAILED. See finding I-1.

**Q3. Is swallowing a `recorder.record` failure acceptable, and is the log clean?** Yes, with a note.
- The recorder is a secondary audit write after the Jira call has already failed. The real error is the Jira failure, which is still thrown (test `stillThrowsJiraUnavailable...`), so the caller gets the real cause. AC-020.3 requires the reason in the timeline, but it also requires the error to be returned. Losing the timeline row is the lesser loss, and the failure is logged at WARN.
- `IssueAssistActionsImpl` is not `@Transactional` (line 31 comment), so a swallowed recorder exception cannot leave a rollback-only transaction.
- The log lines carry only the issue key, the reason code, the HTTP status and the exception class name: `Failed to record {} for {} ({})` and the two Jira lines. There is no ticket content, no exception message and no `e` passed to the logger, so no stack trace or message leaks. This follows the AGENTS rule "never log secrets, ticket content or personal data" (backend/AGENTS.md:231). The tests check it (see Q4).
- The swallow also applies to `confirmDuplicate`, because the helper is shared. That is a behavior change on the confirm path and is covered by the new confirm test (see I-2).

**Q4. Do the tests prove each case?** Yes.
- JiraUnavailable for 503, 500, 429 and 0: JIRA_UNAVAILABLE, 503, MSG06, `cause == null`, and the order dismissed, post, ACTION_FAILED `JIRA_UNAVAILABLE`.
- JiraRejected for 403, 404, 400 and 401: JIRA_REFUSED, 409 CONFLICT, and ACTION_FAILED `JIRA_REFUSED_<status>`.
- NPE from the poster propagates (`isSameAs`), and only DUPLICATE_DISMISSED is recorded (`verifyNoMoreInteractions`). This proves the narrowing.
- Recorder failure: still JIRA_UNAVAILABLE, log has the key and `IllegalStateException`, and does not have the summary, suggestion, "secret-db-detail" or the email. Same for the confirm path.
- The log test asserts the key, `JIRA_UNAVAILABLE`, `503`, and no summary or suggestion.
- Weak spot: the dismiss recorder-failure test uses a `lenient()` stub on a specific `List.of(actionFailed)` argument. If the event's `NOW` changed, the stub would not match and the test would fail on the `isInstanceOfSatisfying` or the log assertion, so a mismatch is visible. This is acceptable.
- Not tested: the 0-status log text `none` (the 0 case runs but the log text is not asserted). Trivial.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-020`: 3/3 acceptance criteria have a test (AC-020.1, AC-020.2, AC-020.3, including the files in this PR). The `!` line (ids in tests but not in the spec: AC-001.72, AC-002.13, AC-002.16, AC-010.13) is old and unrelated to this PR.

## Issues
Informational only (none blocks):
- I-1 IssueAssistActionsImpl.java:258-272 (and the `AutomaticCommentPoster.java:5-8` Javadoc). The new exception contract of `post` is not written down: it must throw only the two Jira exceptions for a Jira failure. Any other RuntimeException is now a 500 with no timeline row. Fix: add one line to the interface Javadoc ("throws JiraUnavailableException or JiraRejectedException for a Jira failure"), so the future implementer sees it. Also update the `IssueAssistActions.dismissDuplicate` Javadoc to mention that other exceptions propagate (optional).
- I-2 IssueAssistActionsImpl.java:287-298. `recordDuplicateActionFailed` is shared, so the best-effort swallow also covers `confirmDuplicate` (the new confirm test covers it) and the "Jira not connected" row. This is consistent and tested. Mention it in the PR description so the reviewer is not surprised.
- I-3 IssueAssistActionsImpl.java:288-298. The catch is `RuntimeException`, wider than needed, but intended for a best-effort audit write, and it logs the class. Acceptable. No change needed.

## Assumptions made (spec does not settle)
- A Jira refusal (4xx) on the automatic comment answers JIRA_REFUSED (409 in the exception, 502 MSG06 through triage). It used to be JIRA_UNAVAILABLE. Grounded in AC-020.3 by analogy and in the confirm path. No spec text states it. If the owner wants the spec explicit, add a clause to AC-020.2 ("IF Jira refuses the comment, THEN ... error and timeline reason JIRA_REFUSED_<status>") through the plan skill. This is optional, not a blocker.
- A failure to write the timeline row must not mask the Jira failure.

## Test Report
Not re-run by me: developer-reported unit run 4454 tests passing and IssueAssist*IT 7 passing (per the card). I ran `sdd.ts trace` only. Reviewed by reading the diff `git diff origin/main...HEAD`; the working tree was clean at the start.
