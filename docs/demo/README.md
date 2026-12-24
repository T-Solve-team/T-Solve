# Dữ liệu và kịch bản demo

Bộ dữ liệu cho buổi demo và bảo vệ: một công ty có phòng IT hỗ trợ nội bộ. Mọi tên người, địa chỉ và số máy đều là giả.

| Tệp | Nội dung | Nạp ở đâu |
|---|---|---|
| `solutions.csv` | 40 lời giải khác nhau, không trùng chủ đề | **Import** → **New import** → **CSV**, loại *Tickets with a Solution* |
| `wiki/*.docx` | 6 trang quy định và hướng dẫn | **Wiki** → Space của phòng IT → **Upload documents** |

## Chuẩn bị (trước buổi demo ít nhất 1 ngày)

1. Dùng một công ty sạch hoặc một Project riêng. Mã ticket là `DEMO-001` đến `DEMO-040`; nạp lần hai sẽ báo trùng.
2. Đăng nhập bằng Project Manager, nạp `solutions.csv`. Preview phải ghi **Valid 40, Error 0**, sau đó chọn **Confirm**.
3. Đăng nhập bằng Knowledge Manager, tải 6 tệp `.docx` lên. Chờ mọi tệp ở trạng thái **Indexed**.
4. Chờ hệ thống tạo chỉ mục cho 40 lời giải, rồi tìm "máy in ra trang trắng". `DEMO-006` (*Máy in tầng 5 in ra trang trắng*) phải đứng đầu.
5. Trong **Project Detail**, bật Issue Assist cho Project.
6. Chạy thử đủ 10 issue bên dưới một lần và ghi kết quả vào bảng cuối trang. Xóa hoặc đóng các issue thử trước buổi demo.

## 10 issue theo kịch bản

Gõ đúng câu ở cột *Nội dung*: các câu cố ý dùng từ khác với lời giải để thấy hệ thống hiểu nghĩa, không chỉ khớp chữ.

| # | Tiêu đề issue | Nội dung | Điều cần thấy |
|---|---|---|---|
| 1 | Làm việc ở nhà cứ bị văng khỏi mạng công ty | Tôi ngồi nhà, cứ khoảng 10 phút là bị thoát ra, vào lại thì được thêm 10 phút. | Bình luận tự động từ `DEMO-001` (*Mất kết nối VPN sau đúng 10 phút khi làm việc ở nhà*). Người báo bấm **Solved**: issue tự đóng |
| 2 | Giấy in ra không có chữ gì | Máy in tầng 5 vừa thay mực, in ra toàn giấy trắng. | Gợi ý `DEMO-006` (*Máy in tầng 5 in ra trang trắng*) |
| 3 | Mở thư cứ bắt nhập mật khẩu | Outlook trên máy tôi vài phút lại hiện ô đăng nhập, nhập đúng vẫn hỏi. | Gợi ý `DEMO-003` (*Outlook hỏi mật khẩu liên tục sau khi chuyển sang Microsoft 365*). Người báo bấm **Not solved**: issue chuyển cho người xử lý |
| 4 | Mua điện thoại mới, không đăng nhập được | Ứng dụng lấy mã nằm trên điện thoại cũ đã bán. | Gợi ý `DEMO-017` (*Đổi điện thoại mới nên không nhận được mã xác thực*) |
| 5 | Lỡ xóa thư mục hợp đồng trên ổ chung | Tôi xóa nhầm sáng nay, thùng rác không có. | Gợi ý `DEMO-019` (*Xóa nhầm thư mục trên ổ dùng chung*) |
| 6 | Chatbot: mượn máy chiếu thế nào? | Hỏi ở **Knowledge Chatbot**, không tạo issue. | Trả lời kèm nguồn là trang Wiki *Quy trình mượn thiết bị* |
| 7 | Máy in tầng 5 in ra trắng tinh | Vẫn máy in tầng 5, giấy trắng. Tạo khi issue 2 còn mở. | Báo **có thể trùng** với issue 2 để người xử lý quyết định |
| 8 | Cần cấu hình máy chủ báo cáo mới cho chi nhánh Đà Nẵng | Cần dựng máy chủ, phân quyền và nối dữ liệu từ ba hệ thống. | Không gợi ý bừa: giao cho người xử lý |
| 9 | Camera cửa kho không ghi hình ban đêm | Ban ngày bình thường, từ 18 giờ không có bản ghi. | Chưa có lời giải: người xử lý viết lời giải trong Jira App, gửi duyệt, Project Manager duyệt |
| 10 | Camera kho ban đêm mất hình | Tạo sau khi lời giải của issue 9 đã được duyệt và tạo chỉ mục. | Gợi ý đúng lời giải vừa viết: **vòng lặp tri thức hoàn chỉnh** |

Issue 9 và 10 là phần quan trọng nhất: lời giải viết hôm nay giúp người gặp sau.

## Khi có sự cố trong lúc demo

- **Chưa có bình luận tự động sau 1 phút:** mở **Issue Assist** trong T-Solve để xem trạng thái, nói về phần đó trong lúc chờ.
- **Chatbot báo lỗi:** máy AI đang bận hoặc mất kết nối. Chuyển sang tìm trong **Solutions**, hoặc dùng bản quay màn hình.
- Luôn có sẵn bản quay màn hình của một lần chạy đủ 10 bước.

## Kết quả chạy thử

| Ngày | Phiên bản | Số bước đạt | Ghi chú |
|---|---|---|---|
| 24/12/2026 | máy cá nhân, không có Jira và AI | nạp 40/40 lời giải | Chưa chạy 10 issue: cần staging |
