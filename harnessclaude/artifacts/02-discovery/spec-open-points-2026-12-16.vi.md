# Các điểm chưa rõ còn lại trong spec

Rà 21 spec ngày 15/12, đối chiếu lại với `origin/main` (`164db982`) ngày 16/12/2026. Số dòng trong file này là của bản main đó.
"Đề xuất" chưa được chốt, trừ khi ghi rõ.

## Đã xử lý, không cần bàn lại

| Điểm | Trạng thái |
|---|---|
| Solution scope PROJECT lọt vào comment tự động và Issue Assist | Đã sửa spec và code trên nhánh `fix/KAN-538-triage-restricted-sources` (triage AC-005.15, AC-009.12; BUG-485, BUG-486). Chưa merge. |
| A3. Bản Update bị Request Changes không sửa tiếp được | Chốt 18/12: sửa trên web. Spec đã sửa: ticket-repository D58, AC-013.5/6/10/11, mới AC-013.18, AC-013.19; ticket-review AC-010.1 (bản Update không có nút "Update in Jira"). Đã approve 18/12, chưa code (KAN-585). |
| A4. Issue do người đóng trong Jira vẫn bị coi là đang mở | Chốt 18/12 theo đề xuất: tracker phát event cả hai chiều. Spec đã sửa: tracker AC-019.6 (ra khỏi Done luôn phát "issue reopened", `wrongSuggestion = false`), mới AC-019.7 (vào Done luôn phát "issue closed" với `CLOSED_IN_JIRA`, giá trị chỉ dùng trong event, không lưu làm outcome), TR6, TR8, Interface Contracts; triage T5. Đã approve 19/12, commit `9d234b8a` trên nhánh `docs/KAN-587-tracker-done-events` (KAN-587), chưa merge, chưa code. |
| Mất tín hiệu Knowledge gap khi job chạy lại | Main đã sửa ở #571: embedding và event nằm trong cùng một transaction (triage AC-011.1). |

## A. Cần chốt

### A1. Ask T-Solve trả Solution hạn chế cho người ngoài Project
- **Spec:** chatbot AC-012.1 (dòng 477), jira-app AC-010.4 (dòng 184).
- **Vấn đề:** trang Ask T-Solve tìm cả Solution scope PROJECT và hiện nguyên nội dung. Người hỏi có thể chưa liên kết tài khoản T-Solve. Chatbot web thì đã loại scope này.
- **Cần chốt:** có loại scope PROJECT khỏi Ask T-Solve không?
- **Đề xuất:** loại, lọc trong chatbot. Không lọc trong `nearestInProjectDepartment` vì triage cần thấy scope PROJECT để gắn `RESTRICTED_SOURCE`.
- **Ảnh hưởng:** nhiều câu "không có nguồn" hơn, nên Knowledge gap tăng.

### A2. Solution Form bỏ qua Jira Security Level
- **Spec:** jira-app AC-004.1 (dòng 122); ticket-repository AC-011.3 (dòng 289) chỉ nói về import và nhập tay.
- **Vấn đề:** Solution viết từ Issue có Security Level được lưu scope DEPARTMENT, nên cả Department tìm thấy.
- **Cần chốt:** (1) có lưu PROJECT không; (2) nếu không đọc được Security Level từ Jira thì chặn nộp hay tạm lưu PROJECT; (3) có rà lại các Solution đã nộp trước đây không.
- **Đề xuất:** lưu PROJECT; không đọc được Jira thì cũng lưu PROJECT; rà dữ liệu cũ một lần.

### A3. Bản Update bị Request Changes không sửa tiếp được
- **Spec:** ticket-repository AC-013.5, AC-013.6, AC-013.11 (dòng 313, 314, 319); jira-app STORY-012 (từ dòng 208); notification AC-005.10 (dòng 159).
- **Vấn đề:** web chỉ cho sửa Draft, Jira chỉ nhận ticket source Solution Form. Trong lúc đó bản cũ đã Unpublished. Lối ra duy nhất là chờ hết hạn, PM gửi lại rồi Reject, sau đó viết lại từ đầu.
- **Cần chốt:** người viết sửa và nộp lại ở đâu?
- **Đề xuất:** trên web, dùng lại editor của Draft. Email của bản Update bỏ nút "Update in Jira", dẫn về web.

### A4. Issue do người đóng trong Jira vẫn bị coi là đang mở
- **Spec:** triage T5 (dòng 33); tracker `IssueClosedEvent` và `IssueStatusChanges` (dòng 356, 359). Design triage đã ghi câu này cho PO (E12).
- **Vấn đề:** tracker chỉ phát "issue closed" khi T-Solve tự đóng. Issue người đóng vẫn gây báo trùng, làm Issue mới thành Complex và không được trả lời tự động.
- **Cần chốt:** tracker phát event khi Issue vào Done, hay triage bỏ qua Issue cũ hơn N ngày?
- **Đề xuất:** tracker phát event cho cả hai chiều, vào và ra khỏi Done. Thiếu chiều ra thì Issue mở lại sẽ bị coi là đã đóng mãi. `IssueClosedEvent.outcome` cần giá trị cho trường hợp người đóng.

### A5. Issue High/Highest không được giao cho ai
- **Spec:** tracker TR5 (dòng 56), AC-018.5 (dòng 247).
- **Vấn đề:** Issue gấp dừng đếm giờ đóng tự động, nhưng spec không nói ai xử lý tiếp. Outcome đứng ở WAITING_FOR_REPORTER.
- **Cần chốt:** có giao Resolver không, và khi nào: ngay khi AI comment, hay sau X giờ làm việc không phản hồi?
- **Lưu ý:** nếu Project tắt tự động đóng thì không có bộ đếm giờ (AC-018.3, dòng 245). Phương án "sau X giờ" vì vậy không chạy cho các Project đó.
- **Đề xuất:** giao ngay khi AI comment.

### A6. Nút Finish gọi AI đồng bộ và thiếu contract
- **Spec:** jira-app AC-004.11 đến AC-004.15 (dòng 126–130), Non-Functional 2 (dòng 94), bảng endpoint (dòng 314).
- **Vấn đề:**
  - Một lần gọi AI được chờ tới 60 giây, trong khi UI chỉ chờ 20 giây và Forge cắt ở 25 giây. AC-004.13 nói "không trả lời" nhưng không có con số.
  - Contract chưa có response cảnh báo, cờ "Submit anyway" và endpoint cho "Solved with an existing Solution".
  - AC-012.7 (dòng 214) không liệt kê hai kiểm tra này cho lần nộp lại.
- **Cần chốt:** chạy nền hay đồng bộ với giới hạn ngắn? Nộp lại và bản Update trên web có quét dữ liệu nhạy cảm không?
- **Đề xuất:** chạy nền như "Rewrite with AI"; quét ở mọi lần nộp.

## B. Hai spec nói ngược nhau

### B1. Mã lỗi site lạ và Workspace bị khóa
- platform AC-002.4, 002.5, 002.7 (dòng 163–166) trả MSG151 và MSG150. fe-foundation AC-011.3, AC-011.4 (dòng 276, 278) chờ MSG119 và MSG120.
- Code trên main cũng lệch, nên đây là **bug thật**. Chưa ghi vào `docs/bug-log.md`.
- Cùng loại: platform AC-006.3 (dòng 240) trả MSG152 cho Jira site chưa nối, jira-app dùng MSG124.
- **Đề xuất:** theo mã của platform. Giữ MSG120 ở luồng đăng nhập vì identity vẫn dùng.

### B2. `MSG_NEW_5` dùng cho hai nội dung
- Chatbot dùng cho lời chào (fe-foundation AC-006.7, dòng 197). import-ticket-list AC-019.7 (dòng 292) dùng cho cảnh báo draft AI chưa mở.
- Ảnh hưởng trực tiếp KAN-502.
- **Đề xuất:** cấp mã mới, ví dụ `MSG_NEW_8`, và thêm vào danh sách mã của fe-foundation.

### B3. Email báo Workspace bị khóa không gửi được
- platform-console AC-008.3 (dòng 181) yêu cầu gửi. worker AC-004.9 (dòng 99) giữ email của Workspace bị khóa và đánh dấu FAILED sau 60 phút.
- **Đề xuất:** ghi rõ email này đi qua `queuePlatform` (worker AC-004.13, dòng 92).

### B4. Dashboard của Project Manager
- dashboard-audit AC-004.4, AC-004.5 (dòng 184, 186) lấy theo Department của tài khoản, không có thì trả 403.
- identity ID5 (dòng 88) cho phép PM không có Department, và một PM có thể quản lý Project ở nhiều Department.
- **Đề xuất:** lấy theo Department của các Project mà PM quản lý, giống knowledge-gap KG2.

## C. Mơ hồ nhỏ

| # | Chỗ | Câu hỏi |
|---|---|---|
| C1 | ticket-review AC-013.5 (dòng 213) và AC-020.1 (dòng 297) | Send-back không gửi thông báo, hay báo PM vì ticket vào Pending review? |
| C2 | wiki AC-009.9 (dòng 207) và AC-009.14 (dòng 212) | Một trang Confluence không đọc được: đánh dấu `notAtSource`, hay coi cả lần sync là lỗi? |
| C3 | ticket-repository AC-014.3 (dòng 332) | Issue mở lại sau khi Reporter trả lời Solved thì có trừ lượt dùng của Solution không? |
| C4 | tracker AC-020.2 (dòng 263) | Lời văn vẫn cho đăng Solution hạn chế khi bỏ đánh dấu trùng. Design OD8 đã chặn, cần sửa spec theo design. |
| C5 | triage AC-003.4 (dòng 95), tracker TR3, dashboard-audit | Câu trả lời của Reporter có ba bộ từ: YES/NO, SOLVED/NOT_SOLVED, "I need a person". Nên thống nhất. |

## D. Đoạn lỗi thời, dễ làm người đọc hiểu sai

| Spec | Nội dung cần dọn |
|---|---|
| tracker STORY-007, 008, 010 | AC-008.3 (dòng 133) ghi đóng form là nộp Solution rỗng; jira-app AC-005.1 ghi là lưu Draft. Endpoint `suggestion-answer` (dòng 326) đã được trang trả lời thay thế. |
| fe-foundation AC-005.1 | Bảng route còn `/search` và `/tickets`, Jira Integration chỉ cho PM; chưa có Solutions, Issue Assist, Knowledge gaps và Review dạng tab. |
| be-foundation AC-004.6, 004.7 (dòng 155, 156) | Vẫn tả bảng `audit_events`, đã được `audit_log_entry` thay (dashboard-audit AC-002.6). |
| project-integration Out of Scope (dòng 271, 273) | Loại trừ accuracy và hạn review theo ngày làm việc, trong khi P14 và P15 yêu cầu cả hai. |
| jira-app Out of Scope (dòng 274–275, 287) | Loại trừ AI draft và ghi nhận "Solved", trong khi AC-005.11 và AC-010.15 yêu cầu cả hai. |
