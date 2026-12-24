---
module: wiki
feature: wiki-confluence-client
task: 25
verdict: pass
attempt: 1
date: 2026-12-19
reviewer: harnessclaude-reviewer
---

# Review: wiki — Task 25: Confluence client and storage-format text

## Summary
Range `default: ab9b01eb..7fc3c9d7`: 7fc3c9d7, plus 3bfc858e, which only adds a bug-log row (BUG-514, a flaky `HttpMetricsLabelIT`). The commit adds `ConfluenceClient` (Basic auth, GET only, 10 s connect / 30 s read timeouts, `readSpace`, `pages` following `_links.next` with a 5,000-page cap and a `shortcut:` comment, `isViewRestricted`) and `ConfluenceException` (MSG50, 502, carrying only the error code and the HTTP status). It also adds `ConfluenceStorageText` (jsoup XML parser, blocks on their own lines, table rows as `header: cell` pairs, macro parameters dropped, then `TextCleaner`) and the jsoup dependency. The code meets AC-009.1, the 502 cases of AC-009.3, the text conversion of AC-009.7 and the restriction read of AC-009.10. No CRITICAL finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Only GET requests, with Basic `email:apiToken`, against `{siteUrl}/wiki/rest/api`. 401 maps to `UNAUTHORIZED`; 403/404 to `FORBIDDEN` (space) or `PAGE_UNREADABLE` (restriction); 5xx, IO, timeouts, an empty body or a bad timestamp to `UNREACHABLE`. All of these raise MSG50 / 502 (AC-009.3). The storage text puts each heading, paragraph and list item on its own line and writes table rows in the AC-007.4 form (AC-009.7). `ancestorIds` are returned so that Task 27 can check the restrictions of ancestors (AC-009.10). |
| Completeness | pass | `NO_SITE` is raised by the caller (`WikiConfluenceServiceImpl.account`, Task 26), not by the client. AC-009.3 is still met end to end. |
| Correctness | pass | `ConfluenceClientTest` has 11 cases, built on `MockRestServiceServer`: Basic auth with GET only, 401/403/404/500, a timeout, the token kept out of `Account.toString` and out of the exception, paging, a next link that leaves the REST API being refused, restrictions, an unreadable page, the page cap and a malformed time. `ConfluenceStorageTextTest` has 6 cases. The main session runs `mvn verify`; this review did not run Maven (see Assumptions). |
| Integration | pass | `Account` is built from `JiraServiceAccount.current().siteUrl()`, the same site string that `JiraRestIssueSource` / `JiraRestIssueCreator` use. `ConfluenceException` follows the `JiraUnavailableException` pattern (MSG50 with `error_message`). |

## Security
- **Token:** it is kept only in `Account`, whose `toString` leaves it out. Exceptions hold only the code and the status, with no cause attached. The response body of a failed call is dropped. Nothing is logged. OK.
- **SSRF:** the base URL is the site the Workspace is bound to, taken from the catalog, never a URL the user supplies. The only text from the answer that is followed is `_links.next`, and only when it starts with `/rest/api/`; it is then joined to the bound site. `_links.webui` is appended after `{site}/wiki`, so its host cannot change. OK.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace wiki STORY-009` → 21/22. The criteria this task owns are all covered by tests in this commit:
- AC-009.1 ✓ (ConfluenceClientTest)
- AC-009.3 ✓ (ConfluenceClientTest)
- AC-009.7 ✓ (ConfluenceStorageTextTest, ConfluenceClientTest)
- AC-009.10 ✓ (ConfluenceClientTest)

AC-009.21 ✗ is not owned by this task. It is tested in `frontend/src/features/audit-log` (KAN-499).

## Issues
None blocking. Informational:
1. INFO — `backend/src/main/java/vn/tsolve/wiki/service/ConfluenceClient.java:49-52, 81-84`: `buildAndExpand(...).encode()` encodes only characters that are illegal in a path, so `/` and `..` in `spaceKey` or `pageId` pass through. The request stays on the same host with the caller's own credentials and is GET only. Still, a key such as `SUP/../../content/1` could pass the `readSpace` check for a space that does not exist. Suggested fix: use `.encode().buildAndExpand(...)` (strict variable encoding), or let Task 26's validation allow only a key pattern such as `[~A-Za-z0-9_-]+`.
2. INFO — `ConfluenceClient.java:41-44`: `SimpleClientHttpRequestFactory` follows redirects on GET. A 3xx from the Atlassian site would be followed, possibly with the Basic header. The risk is low because the host belongs to Atlassian. Suggested fix: subclass the factory and turn `setInstanceFollowRedirects` off.
3. INFO — `ConfluenceClient.java:72`: the `TOO_MANY_PAGES` error code is not in the design's list (`NO_SITE`, `UNAUTHORIZED`, `FORBIDDEN`, `UNREACHABLE`, `PAGE_UNREADABLE`). The spec does not list the codes, so this is not a spec breach. Add the code to the design so the web app can show it.
4. INFO — `backend/src/test/java/vn/tsolve/wiki/service/ConfluenceClientTest.java:38`: the tests use `MockRestServiceServer`, not the WireMock the plan named. As a result, the real 10 s / 30 s timeouts and the real `HttpURLConnection` behaviour (redirects, a closed socket) are not exercised.
5. INFO — `ConfluenceClient.java:153-156`: `https` is not enforced on `siteUrl`. The site comes from the bound Workspace, as the other Jira clients use it, so this is acceptable.

## Assumptions made
- The dispatcher said not to run Maven, to avoid colliding with the main session's `mvn verify`. Test results therefore come from the main session's full run.
- I treat "reads the restrictions of a page's ancestors" (AC-009.10) as met when the client returns `ancestorIds` and Task 27 iterates over them. The client itself checks one page at a time.
- I graded issue 1 informational, not CRITICAL, because the call cannot leave the bound host and uses the Knowledge Manager's own token.

## Test Report
See task-25-wiki-confluence-client-test-report.md (main session full run)
