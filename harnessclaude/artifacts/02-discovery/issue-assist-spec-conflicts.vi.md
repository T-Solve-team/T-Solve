---
type: review-note
date: 2026-12-07
status: applied
language: vi
translation-of: artifacts/02-discovery/issue-assist-spec-conflicts.md
source: cross-check of the Issue Assist redesign specs on main at 02cad59a
brief: artifacts/02-discovery/issue-assist-redesign.md
handoff: artifacts/02-discovery/issue-assist-spec-handoff.md
---

# Issue Assist redesign: conflict giữa các spec module và cách sửa đề xuất

> Bản dịch tiếng Việt của `issue-assist-spec-conflicts.md` (bản tiếng Anh là bản gốc; khi hai bản khác nhau, bản
> tiếng Anh đúng). Mã AC, tên port, tên class, đường dẫn và giá trị enum giữ nguyên tiếng Anh.

Dành cho PO. Handoff mục 6, quy tắc 2: thay đổi dùng chung do PO áp dụng, không phải do một work package. Mỗi cách
sửa bên dưới là **khuyến nghị**; chỗ nào cần PO quyết thì có ghi phương án thay thế.

**Đã kiểm tra gì:** brief, handoff, mục "Required from other modules" của 18 spec module đổi từ KAN-499, và từng
port, loại notification, ngưỡng và giá trị mặc định được nêu tên, đối chiếu với spec của module cung cấp. Không so
từng dòng mọi acceptance criterion của diff khoảng 4.100 dòng.

AC mới bên dưới ghi là "AC mới" không có số: owner của module đặt id kế tiếp còn trống (handoff quy tắc 4: không bao
giờ dùng lại id đã xóa).

## A. Conflict (hai spec, hoặc một spec và brief, nói khác nhau)

| # | Conflict | Ở đâu | Hậu quả nếu build theo spec |
|---|----------|-------|-----------------------------|
| A1 | Email review gửi hai lần | ticket-review STORY-010 (AC-010.1, AC-010.8: tự queue email Reject / Request Changes, nút dẫn tới Jira issue) vs notification N3 và catalogue của nó (SOLUTION_REJECTED, SOLUTION_CHANGES_REQUESTED, email "yes", link tới `/tickets/<uuid>`) | Tác giả nhận hai email với hai link khác nhau |
| A2 | Needs update trong Chatbot | chatbot STORY-019 (AC-019.1–019.6: `SolutionRetrieval.nearest` trả `NEEDS_UPDATE` kèm `status`) vs search AC-010.3 (bỏ mọi ticket không `PUBLISHED`) và search Out of Scope ("until then `nearest` returns Published Solutions only") | Chatbot STORY-019 không bao giờ chạy được; brief nói Needs update hiện kèm cảnh báo trong Chatbot |
| A3 | Đơn vị hạn review | Brief (tính theo Working hours); workspace liệt ticket-review là module dùng `WorkingHours` cho việc này; notification N4 ("N working days"); project-integration giữ `reviewRange` theo ngày lịch; ticket-review dùng ngày lịch giờ Việt Nam | Ba cách hiểu cho một hạn |
| A4 | Độ chính xác gợi ý theo ngưỡng (brief story 22) không có màn hình | triage dòng 47 ("Project Detail shows the suggestion accuracy") vs project-integration P14 (không có trong Project Detail) vs dashboard-audit dòng 315 (không có trên trang này) | API của triage có, nhưng không màn hình nào hiện |
| A5 | Issue có label `tsolve-asked` bỏ qua phát hiện trùng | Brief ("Duplicate detection runs for every new Issue") vs tracker AC-003.1, AC-011.8 (không có suggestion result cho `tsolve-asked`); jira-app AC-015.13 theo tracker | Những Issue này không có Possible duplicate, không có tín hiệu Knowledge gap, không được tính vào coverage của Dashboard |
| A6 | AI draft khi resolve, gợi ý gộp và quét dữ liệu nhạy cảm không có ai gọi | ai "Required from other modules" (jira-app gọi `draftOnResolve` trong job Done, `mergeCandidate` và `scan` từ Solution Form) vs jira-app (WP-01), không nêu cái nào; dòng `ai` của nó vẫn ghi "rewrite only (no AI draft since KAN-371)", trái với chính AC-005.11 (KAN-474) của nó | Brief stories 30, 32, 33 được build trong `ai` nhưng không bao giờ tới người dùng |
| A7 | Notification Needs update được gửi thế nào | ticket-review D-R7 ("`notification` gửi khi có event 'tickets need update' và khi giao việc") vs notification N1 (không có listener; bên gửi gọi `notify`) | Không ai gửi SOLUTION_NEEDS_UPDATE hay SOLUTION_UPDATE_ASSIGNED |
| A8 | ~~Hai nguồn cho ngưỡng confidence mặc định~~ | project-integration P9 nói mặc định là `SUGGESTION_MIN_SIMILARITY`, cùng biến mà triage đọc | **Không phải conflict.** Chỉ là câu chữ, xem cách sửa F8 |
| A9 | "Solved with an existing Solution" (brief stories 30, 31) hiểu hai cách | ai (quyết định của user 05/12): chỉ Issue mà Reporter đánh dấu Solved; dashboard-audit DA13 (quyết định của user 07/12): Resolver resolve Issue bằng một Solution có sẵn trong Solution form, ghi lại là `SolutionUses` | Không module nào ghi lượt dùng của Resolver, nên `resolverUse` của Dashboard luôn null và story 31 chỉ build được một nửa |

## B. Port được bên dùng nêu tên nhưng thiếu trong spec của bên cung cấp

| # | Bên dùng | Cần | Bên cung cấp |
|---|----------|-----|--------------|
| B1 | dashboard-audit (AC-006.6, AC-006.8) | `AssistSettingsHistory(projectId)`. Không có thì không có baseline MTTR | project-integration |
| B2 | dashboard-audit (STORY-007) | `TrackerIssueHistory.issues(projectKey, since)` | tracker |
| B3 | dashboard-audit (DA13) | `SolutionUses.forIssues(issueKeys)` | jira-app / ticket-repository |
| B4 | knowledge-gap | `TriageKnowledgeGapEvent` (shape trong spec knowledge-gap) | triage |
| B5 | jira-app (STORY-015) | Java service đứng sau Issue Assist detail, các thao tác duplicate và đánh dấu sai | triage |
| B6 | project-integration | `JiraSync.requestRun()` và event `JiraSyncFinished(workspaceId, runId)` | identity |
| B7 | project-integration | `TrackerProjectService.listProjects()` kèm category id và tên của từng project | tracker |
| B8 | knowledge-gap | `KnowledgeGapAssignees` | identity |
| B9 | knowledge-gap | `GapLinks` (`solution`, `wikiPage`) | ticket-repository, wiki |
| B10 | jira-app (AC-008.12, AC-008.13) | endpoint review-feedback cũng trả `NEEDS_UPDATE`, `NEW_VERSION_OPEN`, `UNPUBLISHED` | ticket-review |
| B11 | search (STORY-014) | ticket-review nêu tên `TicketFeedbackChangedEvent` và `TicketFeedbackCounts` | ticket-review |
| B12 | knowledge-gap, project-integration | Loại notification `KNOWLEDGE_GAP_REOPENED`, `DEFAULT_RESOLVER_CLEARED` | notification |
| B13 | platform-console (AC-003.1) | Email outbox nhận email platform khi chưa bind Workspace (worker AC-004.2 từ chối) | worker |
| B14 | workspace | platform AC-004.21 dùng `MSG61` thay cho `MSG156`; AC-001.20 cho phép key `workspace_id`; AC-004.23 chấp nhận link lại cùng site trên cùng Workspace | platform |

## C. Nhỏ

| # | Vấn đề |
|---|--------|
| C1 | dashboard-audit cố định ngày và job đêm theo `Asia/Ho_Chi_Minh`; tracker, knowledge-gap và notification lấy time zone từ `WorkingHours` |

## D. Lượt thứ hai (07/12, cùng commit 02cad59a): đã đọc các criteria thay đổi của cả 18 spec

A1–A9, B1–B14 và C1 ở trên vẫn đúng tại 02cad59a. Phát hiện mới:

| # | Conflict | Ở đâu | Hậu quả nếu build theo spec |
|---|----------|-------|-----------------------------|
| D1 | Hai quy tắc về ai được mở một Solution | search Terms "Usable by the user" (DEPARTMENT: Department của nó; COMPANY: mọi Ticket Resolver và Project Manager; PROJECT: chỉ member của Project đó) vs ticket-repository AC-008.1 (Ticket Detail chỉ theo `canAccessDepartment` của Project của ticket, không xét scope). search ghi đây là "Proposed shared change"; ticket-repository (đã approve) chưa đổi. jira-app AC-015.2/015.4, knowledge-gap `GapLinks.solution`, ticket-repository D53/AC-012.5 và ticket-review D-R6 đều trỏ về AC-008.1 | Solution COMPANY của Department khác được liệt kê trên Solutions nhưng Ticket Detail trả 403; Solution PROJECT (Jira security level) mở được trong Ticket Detail và panel Jira cho bất kỳ ai có quyền vào Department của nó, làm lộ kiến thức bị giới hạn |
| D2 | Chatbot bỏ qua scope DEPARTMENT | search Terms "Workspace Solution" và chatbot Requirement 2 (mọi Department, chỉ bỏ PROJECT; quyết định của user 05/12, WP-04) vs glossary "Solution scope: its Department (the default)" | Solution DEPARTMENT trả lời người của mọi Department trong Chatbot, nên COMPANY ở đó không có ý nghĩa. PO: giữ và sửa câu chữ glossary, hoặc lọc Chatbot theo scope như search |
| D3 | Project không có Department, hoặc đổi Department | project-integration P6, P7, AC-015.2, AC-015.3 (`project.department_id` nullable, quyết định lại sau mỗi lần Jira sync) vs search "Searchable ticket" (Department của Project `ACTIVE`), triage T2, ticket-repository AC-008.1, các quy tắc scope của dashboard-audit — tất cả đều giả định có đúng một Department | Solution của Project mất Department biến khỏi search, Chatbot và gợi ý mà không báo; Solution của Project đổi Department tới tay người của Department kia. Không spec nào nói chuyện gì nên xảy ra |
| D4 | Audit action nằm ngoài enum | wiki AC-009.16 ghi action `KNOWLEDGE_SOURCE_CHANGE` (target type `WIKI_SPACE`) vs dashboard-audit AC-002.6 (cột `action` giới hạn trong `AuditAction`) và AC-002.14 (danh sách không có giá trị này). ticket-repository AC-013.17 và ticket-review AC-018.2 ghi audit entry mà không nêu action | Lệnh insert bị constraint của database từ chối: link, unlink hay sync Confluence bị lỗi hoặc mất audit entry |
| D5 | "Resolver của Project" hiểu hai cách | identity ID18, AC-015.2 (`ProjectRoles.isResolver`: một dòng `MEMBER`; Project Manager không bao giờ là Resolver của cùng Project) và jira-app "Resolver member" vs triage T6, AC-008.6, AC-009.8 ("a Ticket Resolver who is a member of the issue's Project": Workspace Role, mà ID4 cấp cho bất kỳ ai là Resolver của bất kỳ Project nào) | Project Manager của B đồng thời là Resolver của A có thể đánh dấu sai và xác nhận duplicate trong B trên web nhưng không làm được trong panel Jira. Chọn một quy tắc (khuyến nghị: `ProjectRoles.isResolver`) và quyết định Project Manager có được làm các thao tác này không |
| D6 | Một câu hỏi còn mở trong spec | wiki AC-009.10 `[NEEDS CLARIFICATION]` (giới hạn trang Confluence, C2/C2b) vs handoff mục 7 (không còn câu hỏi mở khi Done) | wiki STORY-009 không thể approve như đang viết |
| D7 | Hợp đồng tiến độ batch chưa thống nhất | import-ticket-list muốn `BatchProgress.onIssueDone` truyền thêm `BatchDraft` (quyết định A5); ai STORY-009 chỉ truyền position, done và total | Không phải bug: import gọi `draftBatch` từng dòng một cho tới khi owner của ai trả lời |

### Đã áp dụng 07/12 (các spec chưa approve; mỗi cái có một dòng Changelog, `sdd.ts check` sạch)

| Phát hiện | Spec đã đổi | Thay đổi |
|-----------|-------------|----------|
| A2 (F2) | search | Terms "Workspace Solution", AC-010.2, AC-010.3, `RetrievedSolution.status`, Out of Scope; dòng "Required from other modules" của chatbot đổi theo |
| A1 (phía notification của F1), B12 | notification | Mười ba loại (`KNOWLEDGE_GAP_REOPENED`, `DEFAULT_RESOLVER_CLEARED`); link Knowledge gap và Project; `NotificationTarget.jiraIssueKey`; AC-005.10 "Update in Jira" |
| D4 (phía dashboard), C1 (F-C1) | dashboard-audit | AC-002.16 (`KNOWLEDGE_SOURCE_CHANGE`, `WIKI_SPACE`); ngày của dashboard theo time zone của Workspace (AC-004.2, AC-004.3, AC-006.2, AC-007.5, contract) |
| D7 | ai, import-ticket-list | ai AC-009.4 và `BatchProgress.onIssueDone(…, BatchDraft draft)`; bỏ câu tạm thời trong import |

Còn mở (tại 07/12): phía ticket-review của F1 (STORY-010 retire, STORY-020), F3, F4, F5, F6, F8, F9, các dòng F-B
trừ B12, D1, D2, D3, D5, D6, và audit action của ticket-repository AC-013.17 và ticket-review AC-018.2 — chúng đổi
spec đã approve hoặc cần PO quyết. (Tất cả đã áp dụng ngày 08/12, xem mục E.)

---

## Cách sửa đề xuất

### F1 — Notification review đi qua `notification` (sửa A1, A7)

Giữ cả hai quyết định của user: N3 (notification gửi mọi email) và KAN-464 (email review dẫn tới Jira issue, nơi
tác giả sửa Solution).

**ticket-review**
- Sửa câu chữ D-R7: "ticket-review gọi `NotificationService.notify` (notification N1, N2) sau khi transaction commit
  và không bao giờ tự soạn email."
- STORY-010 retire (xóa AC-010.1–010.9). STORY-020 mới "Báo cho mọi người về sự kiện review", mỗi ý một AC mới:
  - WHEN một ticket Solution Form hoặc ticket có source Update vào Pending review, THE backend SHALL gọi `notify`
    với SOLUTION_WAITING_REVIEW, target là Ticket, người nhận là các Project Manager của Project (`ProjectRoles`).
  - WHEN một quyết định Reject, Request Changes hoặc Approve commit, THE backend SHALL gọi `notify` một lần cho mỗi
    Ticket được quyết định với SOLUTION_REJECTED (text = lý do), SOLUTION_CHANGES_REQUESTED (text = comment) hoặc
    SOLUTION_APPROVED, người nhận là người viết.
  - IF một Ticket được quyết định không có Account người viết, THEN THE backend SHALL không gọi `notify` cho nó và
    vẫn gọi cho các Ticket khác (trước là AC-010.5).
  - WHEN AC-017.3 chuyển một Ticket sang Needs update, THE backend SHALL gọi `notify` với SOLUTION_NEEDS_UPDATE,
    text = lý do của tín hiệu, người nhận là người viết và các Project Manager của Project.
  - WHEN AC-018.2 lưu người được giao cập nhật, THE backend SHALL gọi `notify` với SOLUTION_UPDATE_ASSIGNED, người
    nhận là người được giao.
  - WHEN JOB-02 chạy, THE job SHALL gọi `notify` với REVIEW_DEADLINE_NEAR cho mỗi Ticket theo notification N4.
  - IF `notify` lỗi, THEN quyết định SHALL vẫn được commit và THE API SHALL trả lời như khi thành công
    (notification N9).
- "Required from other modules": thêm `notification` (`NotificationService.notify`, các loại của N2) và `identity`
  (`ProjectRoles.projectManagers`).

**notification**
- `notify` nhận thêm, với target là Solution, Jira source key (tùy chọn) của Ticket.
- AC mới: WHEN email SOLUTION_REJECTED hoặc SOLUTION_CHANGES_REQUESTED được queue cho một Solution có Jira source
  key và Jira site của Workspace là URL https, THE email SHALL có thêm nút "Update in Jira" tới
  `<Jira site URL>/browse/<key>` (như ticket-review AC-010.8 từng làm); ngược lại chỉ có "Open in T-Solve".
- N3: bỏ "Proposed shared changes" cho ticket-review khi F1 đã áp dụng ở đó.

### F2 — Chatbot đọc Solution đang Needs update (sửa A2)

**search** (spec chưa approve, nên không mất khóa code nào)
- Sửa câu chữ AC-010.3: "IF một ticket không phải `PUBLISHED` hay `NEEDS_UPDATE`, Department của nó không `ACTIVE`,
  Solution scope là `PROJECT`, hoặc similarity dưới `minSimilarity`, THEN THE backend SHALL bỏ nó …".
- AC-010.2: mỗi kết quả kèm `status` (`PUBLISHED` | `NEEDS_UPDATE`); `RetrievedSolution` thêm `status`.
- Out of Scope: xóa dòng "A Solution in Needs update in the Chatbot's sources … Published Solutions only".
- `nearestInProjectDepartment` giữ nguyên (chỉ Published): triage không bao giờ được gửi Solution Needs update trong
  Automatic comment.

### F3 — Hạn review tính theo ngày làm việc (sửa A3)

**Khuyến nghị:** ngày làm việc theo Working hours của Workspace. Khớp brief (không tính cuối tuần), đã khớp
notification N4, và `reviewRange` vẫn là số nguyên.
**Thay thế (không đổi code):** ngày lịch ở mọi nơi; khi đó sửa câu chữ brief và N4 ("N days") và bỏ ticket-review
khỏi danh sách module dùng `WorkingHours` của workspace.

Nếu theo khuyến nghị:
- **ticket-review:** sửa câu chữ quy tắc GBR-10: hạn review = ngày vào hàng chờ theo time zone của Workspace cộng
  `reviewRange` ngày làm việc (các ngày trong tuần của `WorkingHours`); AC-007.4, AC-013.5 (send-back) và AC-014.3,
  AC-014.4 (JOB-02 hết hạn) dùng cùng quy tắc và time zone của Workspace thay cho "Vietnam time". Thêm `workspace`
  `WorkingHours` vào "Required from other modules".
- **project-integration:** `reviewRange` nghĩa là ngày làm việc; nhãn "Review deadline (working days)"; text MSG44
  "Review deadline must be a whole number of working days, 1 or more."; bỏ dòng "Proposed shared changes" về điểm
  này.
- **Brief (PO):** "the review deadline counts in working days of the Working hours".

### F4 — Độ chính xác theo ngưỡng trên Project Detail (sửa A4)

**project-integration**
- Sửa câu chữ P14: "Project Detail hiện độ chính xác theo ngưỡng của triage (triage STORY-010) cạnh ngưỡng
  confidence."
- AC mới: WHEN tab Settings của Project Detail tải cho một Project Manager của Project, THE web app SHALL gọi
  `GET /api/v1/projects/{projectId}/suggestion-accuracy` và hiện, cho mỗi ngưỡng, độ chính xác triage trả về, hoặc
  "Not enough data" khi Project có ít hơn 30 câu trả lời của Reporter.
- AC mới: IF lời gọi đó lỗi, THEN THE web app SHALL hiện MSG06 thay cho bảng và phần còn lại của tab vẫn dùng được.
- "Required from other modules": thêm `triage` (endpoint của AC-010.1).
- triage và dashboard-audit: không đổi.

### F5 — Phát hiện trùng cả với Issue `tsolve-asked` (sửa A5)

**Khuyến nghị:** chạy triage, không đăng gì. Issue được tạo sau khi Ask T-Solve không tìm ra câu trả lời chính là
trường hợp mà người khác có thể đã có Issue đang mở cho cùng sự cố.
**Thay thế (không đổi code):** giữ việc bỏ qua và sửa câu chữ brief: "Duplicate detection runs for every new Issue
except one created from Ask T-Solve".

Nếu theo khuyến nghị:
- **tracker:** sửa câu chữ AC-011.8: "IF issue mới có label `tsolve-asked`, THEN THE tracker SHALL lưu suggestion
  result và chạy suggestion job như mọi issue, truyền `askedBefore` true vào `SuggestionSearch`, và không đăng
  Automatic comment"; AC-003.1 bỏ ngoại lệ `tsolve-asked`.
- **triage:** T4 thêm lý do Complex `ASKED_BEFORE`, xét đầu tiên; Possible duplicate và event Knowledge gap vẫn
  chạy. `IssueSuggestion.complexReason` thêm `ASKED_BEFORE`.
- **jira-app:** AC-015.13 bỏ "created from Ask T-Solve with `tsolve-asked`"; dòng `tracker` của "Required from other
  modules" đổi theo.
- dashboard-audit: không đổi. Những Issue này tính là Complex trong coverage.

### F6 — Solution Form dùng các thao tác AI mới (sửa A6)

**jira-app**
- AC-005.7: thêm nhánh lỗi: IF tracker outcome của Issue (`IssueOutcomes`) là SOLVED_AUTOMATICALLY hoặc
  CLOSED_NO_RESPONSE, hoặc timeline có DUPLICATE_LINKED, THEN THE server SHALL không tạo Draft. Thiếu điều này, lần
  chuyển sang Done do chính T-Solve làm sẽ tạo Draft và bắt đầu nhắc hằng ngày.
- Sửa câu chữ AC-005.11: job gọi `SolutionAiService.draftOnResolve(issue, outcome)` với cách map do `ai` liệt kê.
  Kết quả rỗng thì giữ nguyên Draft của AC-005.7.
- AC mới (gợi ý gộp): WHEN người dùng bấm Finish, THE server SHALL gọi `mergeCandidate(userId, content)`; IF nó trả
  về một Solution, THEN THE Jira App SHALL hiện "Very close to {title} ({similarity})" với "Open it", "Solved with
  this Solution" (F9) và "Submit anyway", và SHALL chỉ submit khi chọn "Submit anyway".
- AC mới (quét): WHEN người dùng bấm Finish, THE server SHALL gọi `SensitiveDataScanner.scan(sections)`; IF có
  phát hiện, THEN THE Jira App SHALL liệt kê loại, section và đoạn trích đã che của từng cái và chỉ submit khi người
  dùng xác nhận; IF `aiChecked` là false, THEN THE Jira App SHALL hiện thêm "AI could not check this text".
- AC mới: IF `mergeCandidate` hoặc `scan` lỗi, THEN THE Jira App SHALL submit như trước; không cái nào chặn Finish.
- "Required from other modules", sửa câu chữ dòng `ai`: `SolutionAiService.draftOnResolve`, `mergeCandidate`,
  `rewrite` và `SensitiveDataScanner.scan`.

### F8 — Câu chữ về ngưỡng mặc định (A8)

**project-integration:** AC-018.1 nêu rõ mỗi giá trị trong `defaults` lấy từ đâu: `SUGGESTION_MIN_SIMILARITY` và bốn
biến `REVIEW_NEEDS_UPDATE_*`, đọc giống cách triage và ticket-review đọc.

### F9 — Resolver có thể giải quyết Issue bằng một Solution có sẵn (sửa A9, B3)

Giữ cả hai cách hiểu: Reporter đánh dấu Solved (ai, không draft) và Resolver dùng (DA13). Không đổi `ai`.

- **jira-app:** AC mới: WHILE Solution Form đang mở cho một Resolver member, THE Jira App SHALL đưa ra "Solved with
  an existing Solution" với Solution được gợi ý, hoặc merge candidate của F6. WHEN người dùng xác nhận, THE server
  SHALL ghi lượt dùng qua ticket-repository, xóa Draft của người dùng và không submit Solution nào. IF Solution được
  chọn không còn Published hoặc Needs update, THEN THE server SHALL từ chối với 409 và không đổi gì.
- **ticket-repository:** AC mới: lưu một lượt dùng cho mỗi Issue (`issue_key`, `ticket_id`, `account_id`,
  `used_at`); cộng vào số lượt dùng của Ticket (brief story 31); cũng ghi lượt dùng khi tracker publish "issue
  closed" với outcome SOLVED_AUTOMATICALLY (`bestTicketId`, không có Account).
- **ticket-repository:** cung cấp `SolutionUses.forIssues(Collection<String> issueKeys)` →
  `Map<String, SolutionUse(UUID ticketId, UUID accountId, Instant usedAt)>`, chỉ lượt dùng của Resolver
  (`accountId` khác null), như dashboard-audit DA13 đọc.

### F-B — Các port còn thiếu

| # | Bên cung cấp | Hợp đồng đề xuất |
|---|--------------|------------------|
| B1 | project-integration | `AssistSettingsHistory`: `Optional<Instant> firstEnabledAt(UUID projectId)`, `List<ThresholdChange> thresholdChanges(UUID projectId, Instant from, Instant to)`, `ThresholdChange(Instant at, BigDecimal oldValue, BigDecimal newValue)` (null = mặc định của Workspace). Được ghi bởi `PUT …/settings` và khi activate. Project đã active lúc thay đổi được deploy lấy thời điểm của changeset làm `firstEnabledAt`; điều này phải nói rõ, vì baseline MTTR bắt đầu từ thời điểm đó |
| B2 | tracker | `TrackerIssueHistory.issues(String projectKey, Instant since)` → `List<TrackerIssueRecord(key, createdAt, resolvedAt, statusCategory, statusCategoryChangedAt, reporterAccountId)>`, một JQL search qua gateway `JiraClient` hiện có; rỗng khi Jira lỗi, job dashboard ghi nhận lần chạy thất bại |
| B3 | ticket-repository | Xem F9 |
| B4 | triage | Dùng `TriageKnowledgeGapEvent` đúng như spec knowledge-gap viết, publish một lần cho mỗi Issue key trong transaction lưu suggestion result, khi Confidence null hoặc dưới ngưỡng |
| B5 | triage | Đặt tên một Java service, ví dụ `IssueAssistPanel`: `detail(issueKey, accountId)` (kết quả AC-009.4 + `duplicateOpen` + `markedWrong`), `confirmDuplicate` / `dismissDuplicate(issueKey, accountId)` với các kiểm tra của AC-009.7, AC-009.8, `markWrong(issueKey, accountId, reason)` với các kiểm tra AC-008.x, `wrongReasons()`, `detailPath(issueKey)` |
| B6 | identity | Cung cấp `JiraSync.requestRun()` → `UUID runId` (run đang chờ nếu đã có) và publish `JiraSyncFinished(UUID workspaceId, UUID runId)` sau một run đã commit; xác nhận quyết định ID1 |
| B7 | tracker | `TrackerProjectRef(key, name, categoryId, categoryName)`; các trường category null khi project không có |
| B8 | identity | Implement `KnowledgeGapAssignees` đúng như knowledge-gap khai báo |
| B9 | ticket-repository, wiki | `GapLinks.solution` (ticket-repository, chỉ Published, quy tắc AC-008.1); `GapLinks.wikiPage` (wiki, quy tắc AC-001.8). Hai bean của một interface: tách thành `GapSolutionLinks` và `GapWikiLinks`, hoặc để knowledge-gap ghép hai port |
| B10 | ticket-review | Đổi AC-009.13 (endpoint feedback): thêm mã `NEEDS_UPDATE` (reason = quyết định NEEDS_UPDATE mới nhất), `NEW_VERSION_OPEN`, `UNPUBLISHED` (tên manager, reason tùy chọn), cho mọi member của Project của Issue |
| B11 | ticket-review | "Required from other modules": `search` `TicketFeedbackChangedEvent` (trigger của D-R4) và `TicketFeedbackCounts` (cách đếm của AC-017.1) |
| B12 | notification | Catalogue lên 13 loại: `KNOWLEDGE_GAP_REOPENED` (bên gửi knowledge-gap, target Knowledge gap, người nhận là assignee, email no, "Knowledge gap reopened") và `DEFAULT_RESOLVER_CLEARED` (bên gửi project-integration, target Project, người nhận là các Project Manager, email no, text như project-integration đề xuất) |
| B13 | worker | Sửa câu chữ AC-004.2: email được queue khi chưa bind Workspace thì lưu trong platform outbox của Jobs database và được gửi bởi cùng sender; ngoài ra không ai được queue loại này |
| B14 | platform | Áp dụng ba yêu cầu của workspace như đã viết |

### F-C1 — Time zone (C1)

**dashboard-audit:** ngày của kỳ (AC-004.2, AC-005.2) và ngày của job đêm (AC-007.5) dùng time zone của
`WorkingHours` thay cho `Asia/Ho_Chi_Minh` (cùng giá trị mặc định).

## Thứ tự làm

1. Áp dụng trước, vì build theo spec sẽ gây bug: F1 (ticket-review, notification), F2 (search), F6 và F9
   (jira-app, ticket-repository).
2. PO quyết A3 và A5 (khuyến nghị hay thay thế), rồi F3 và F5.
3. F4, F8, F-C1 và các dòng F-B, mỗi cái trên branch Change Mode của bên cung cấp.

Cần approve lại sau các chỉnh sửa này: ticket-review, project-integration, tracker, triage, jira-app,
ticket-repository, identity, worker và platform hôm nay đã approve, nên sửa chúng sẽ khóa code cho tới khi approve
lại. search, chatbot, ai, dashboard-audit và notification chưa approve, nên sửa bây giờ không mất gì.

## E. Đã áp dụng 08/12 — mọi phát hiện còn mở, kèm quyết định đã chọn

User (Đặng Nhật Minh), 08/12: "fix them all". Chỗ nào còn quyết định mở của PO thì lấy phương án khuyến nghị ở trên
(quy tắc thường trực: chọn phương án tốt nhất và ghi log ở đây). Mỗi spec dưới đây có một dòng Changelog và qua
`sdd.ts check`. Chưa thêm task cho các story mới: owner của từng module tự thêm (plan skill, Change Mode bước 5).

### Quyết định

| # | Câu hỏi | Phương án | Đã chọn | Lý do |
|---|---------|-----------|---------|-------|
| A1/A7 | Ai gửi email và notification review | ticket-review tự soạn / `notification` gửi | `notification` gửi; ticket-review gọi `notify` (viết lại STORY-010, thêm STORY-020) | Giữ N3 và KAN-464; mỗi sự kiện một email. STORY-010 được giữ (viết lại, xóa năm id) thay vì retire, để các task đã làm vẫn trace được |
| A3 | Đơn vị hạn review | ngày làm việc / ngày lịch | Ngày làm việc theo `WorkingHours` (ticket-review D-R8) | Brief, notification N4 và workspace đã nói vậy |
| A4 | Độ chính xác theo ngưỡng hiện ở đâu | Project Detail / Dashboard / không đâu | Project Detail, tab Settings (project-integration AC-018.11, AC-018.12) | Đặt cạnh ngưỡng mà nó giúp chọn; API của triage đã có |
| A5 | Issue `tsolve-asked` | chạy triage, không comment / giữ việc bỏ qua | Chạy triage, không Automatic comment, giao cho Resolver; lý do Complex `ASKED_BEFORE` | Brief chạy phát hiện trùng cho mọi Issue; đây là Issue dễ có duplicate nhất |
| A6 | Ai gọi `draftOnResolve`, `mergeCandidate`, `scan` | jira-app gọi / bỏ | jira-app AC-004.11–004.13, AC-005.11, AC-005.13 | Brief stories 30, 32, 33 |
| A9/B3 | Ai ghi "solved with an existing Solution" | jira-app + ticket-repository / để null | jira-app AC-004.14 ghi qua ticket-repository STORY-014 (`SolutionUses`) | Dashboard DA13 (quyết định của user 07/12) |
| D1 | Ai được mở một Solution | quy tắc Solution scope / chỉ Department | Quy tắc Solution scope trong ticket-repository AC-008.1 | Chỉ xét Department làm lộ Solution PROJECT và từ chối Solution COMPANY |
| D2 | Chatbot và scope DEPARTMENT | giữ (sửa câu chữ glossary) / lọc | Giữ; sửa câu chữ glossary "Solution scope" | Quyết định của user 05/12 (WP-04) đã chọn vậy; không đổi code |
| D3 | Project không có Department hoặc đổi Department | Solution đi theo Project / cố định | Đi theo Department hiện tại của Project (ticket-repository D54, project-integration P6); không có thì "Waiting to complete" (P7), không ai tìm thấy | Khớp với code (Department đọc lúc query) và P7 đã báo cho các Project Manager |
| D4 | Audit action | đặt tên | `SOLUTION_VERSION_CHANGE`, `UPDATE_ASSIGNED` (dashboard-audit AC-002.17) | Constraint của `AuditAction` từ chối action không có tên |
| D5 | "Resolver của Project" | `ProjectRoles.isResolver` / Workspace Role | `ProjectRoles.isResolver`; Project Manager của Project đó không phải Resolver (triage T6) | Cùng quy tắc với identity ID18 và jira-app |
| D6 | Giới hạn trang Confluence (C2, C2b) | đề xuất / map / bỏ qua | Đề xuất: trang bị giới hạn chỉ Knowledge Manager xem, không vào AI; không map quyền space | Brief story 80; cùng cách user đã chọn cho C1b–C9 |
| N1 | Issue Complex dưới ngưỡng không tới ai | giao mọi Issue Complex / giữ | Giao cho mọi lý do trừ `ASSIST_OFF` (tracker AC-016.2) | Brief: "Every other Issue … goes to a Resolver"; Project tắt Assist đã chọn không tự động hóa |
| N2 | Requirement cũ KAN-128/129 và KAN-127 | xóa / đánh dấu | Đánh dấu tiêu đề "retired 06/12, history only" | Đoạn mở đầu đã nói vậy; giữ text làm lịch sử |
| N3 | `scope` chỉ hai thứ khác nhau | đổi tên / giải thích | Giải thích trong glossary và contract của ticket-repository | Đổi tên cột CSV làm hỏng mọi template đang dùng |
| B9 | `GapLinks` có hai bên implement | mỗi bên cung cấp một port / một bean ghép cả hai | `GapSolutionLinks` (ticket-repository AC-014.6) và `GapWikiLinks` (wiki AC-001.13) | Mỗi interface một bên implement |

### Spec đã đổi

| Spec | Đã approve trước đó? | Phát hiện |
|------|----------------------|-----------|
| ticket-review | có | A1, A3, A7, B10, B11, D4 |
| notification | có | A1 (bên gửi trong catalogue) |
| dashboard-audit | có | D4, tham chiếu B1–B3 |
| ticket-repository | có | D1, D3, D4, A9, B3, B9, N3 |
| triage | có | A5, D5, B4, B5 |
| tracker | có | A5, N1, B2, B7 |
| jira-app | có | A5, A6, A9, B5 |
| project-integration | có | A3, A4, A8, B1, B6, B7, D3, N2 |
| identity | có | B6, B8 |
| knowledge-gap | có | B4, B8, B9 |
| wiki | không (đã đổi sau khi approve) | D6, B9 |
| worker | có | B13 |
| platform | có | B14 |
| workspace, platform-console, search | có | chỉ text contract, không đổi criterion |
| glossary, brief | — | D2, N3; N1 |

Mọi spec đã approve ở trên bị khóa lại cho tới khi user approve (`sdd.ts approve <module>`).
