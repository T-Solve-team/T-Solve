---
module: platform-console
date: 2026-12-06
source: grilling session (WP-12, KAN-511) — Issue Assist redesign v2
inputs: 02-discovery/issue-assist-redesign.md (stories 83–93), 02-discovery/issue-assist-spec-handoff.md, ADR-0006
status: decisions settled, input for spec.md (harnessclaude plan)
---

# Platform Console v2 — bảng tổng hợp quyết định

Nguyên tắc chung: **ưu tiên tiện cho khách nhất**, vẫn giữ luật bảo mật. Diagram v1 trong `docs/diagrams/` không
dùng cho v2 (sẽ vẽ lại).

## 1. Phạm vi

| # | Quyết định |
|---|------------|
| Q1 | **Console:** story 83, 84, 85, 86, 88, 93 + phần giao diện của 87, 89. **Platform (WP-11):** nhãn metric theo Workspace, dashboard Grafana "Tenant load", story 90, 91, 92. Operator Audit chỉ ghi thao tác làm trong Console. |
| Q2 | Bỏ form "Operator tự tạo Workspace". Workspace mới chỉ do duyệt đăng ký (hoặc ops script). |
| Q10a | Bỏ ô Jira site URL khi tạo; Admin nối Jira ở Workspace Setup (UC-10). |
| Q10b | Bỏ màn hình "Mời Admin đầu tiên"; thêm nút **"Gửi lại email mời"** trên bảng Workspace, chỉ hiện khi chưa có Admin nào đăng nhập (MSG140). |
| Q11 | Spec v2 gồm cả luồng đăng ký; khi code: phần monitor trước, đăng ký sau. |

## 2. Công ty tự đăng ký (`tsolve.io.vn/signup`)

| # | Quyết định |
|---|------------|
| Q3 | Trang đăng ký ở domain gốc `tsolve.io.vn/signup`. |
| Q15 | Console làm trang và API đăng ký; platform làm Caddy + `HostClassifier` cho domain gốc; fe-foundation thêm cây route cho domain gốc. |
| Q16 | API cùng domain: `tsolve.io.vn/api/v1/signups` (không CORS). |
| Q17 | `tsolve.io.vn/` chuyển thẳng sang `/signup`; trang giới thiệu ngoài phạm vi. |
| Q22 | Luồng kiểu Slack/Atlassian: (1) email công ty → (2) mã 6 số → (3) tên công ty + subdomain → (4) Gửi → Chờ duyệt. |
| Q4 | Xác minh email bằng **mã 6 số** nhập trên trang; Google domain = phần sau @ của email. |
| Q24 | Mã hết hạn 10 phút · sai 5 lần thì huỷ mã · gửi lại sau 60 giây, tối đa 5 lần/giờ/email, mã mới huỷ mã cũ · tối đa 10 yêu cầu mã/giờ/IP · dán 6 số tự điền, đủ 6 số tự kiểm tra · mã ở tiêu đề email · email có thêm nút **"Xác minh"** (link dùng một lần). Số liệu trong `.env`. |
| Q24b | Link không dùng được → trang riêng theo lý do: hết hạn (nút gửi mã mới đến email che `a***@acme.com`), đã dùng (tiếp tục đăng ký), bị thay bằng mã mới hơn, bị khoá, link sai. Mở link trên thiết bị khác vẫn tiếp tục; trang trên máy ban đầu tự chuyển bước. |
| Q23 | Bước 1 luôn trả lời "Đã gửi mã" (chống dò tài khoản). Domain đã có Workspace → báo **sau khi nhập đúng mã**: "Công ty bạn đã có Workspace tại …" + nút "Mở Workspace". |
| Q25a | Email miễn phí (gmail, yahoo, outlook, hotmail, live, icloud — danh sách cấu hình) bị chặn ngay khi gõ: "Vui lòng dùng email công ty". |
| Q25b | Tra MX: không phải Google → **cảnh báo, không chặn**; màn hình duyệt hiện nhãn "MX không phải Google". |
| Q30 | Công ty không dùng Google Workspace (ví dụ `fpt.com` chạy Microsoft 365): **giữ cảnh báo, nói rõ hơn** ("T-Solve hiện chỉ đăng nhập được bằng Google Workspace…"); màn hình duyệt hiện cảnh báo và gợi ý Reject với lý do soạn sẵn; ghi giới hạn vào spec; đề xuất PO làm đăng nhập Microsoft ở bản sau. Không đổi phạm vi WP-12. |
| Q31 | Kiểm tra Google Workspace (MX) **chuyển lên bước nhập email**, trước khi gửi mã: MX là thông tin DNS công khai nên kiểm tra sớm không lộ gì thêm; khách thấy cảnh báo ngay và chọn "Continue anyway" hoặc "Change the email". Việc công ty đã có Workspace hay chưa vẫn chỉ báo sau khi nhập đúng mã (Q23). |
| Q26 | Tên công ty: bắt buộc, 1–200 ký tự, cắt khoảng trắng, cho tiếng Việt và ký tự thông thường, **được trùng tên**. Subdomain gợi ý từ tên (bỏ dấu, chữ thường, `-`, bỏ "công ty / TNHH / cổ phần / JSC / Co., Ltd"); trùng thì gợi ý tên khác; khách sửa thì ngừng tự điền. |
| Q26b | Subdomain 1–63 ký tự theo luật hiện có (RFC 1123, platform AC-002.4, MSG126); tên dành riêng MSG139. Form ghi "Subdomain không thể thay đổi sau khi tạo". |
| Q20 | Kiểm tra subdomain ngay khi gõ (còn trống / MSG125 / MSG126 / MSG139), hiện trước `https://<subdomain>.tsolve.io.vn`. |
| Q28 | API kiểm tra subdomain **bắt buộc có vé xác minh**; giới hạn mặc định **30 lần/phút cho mỗi vé** (cửa sổ trượt); chạm giới hạn thì trang hiện "Đang kiểm tra…" và tự thử lại. Không CAPTCHA ở bước này. |
| Cấu hình | **Mọi** con số giới hạn, ngưỡng, thời gian đều nằm trong `.env`, đổi chỉ cần khởi động lại; đặt theo sức chịu tải đo được của server (load test). Các mặc định là đề xuất. |
| Q19 | Gửi form là **giữ chỗ** subdomain và Google domain (email đi theo domain). Bị từ chối → trả chỗ. Cùng email gửi lại → thay đăng ký đang chờ (đăng ký cũ hết hiệu lực). |
| Q29 | Đăng ký Bị từ chối / Bị thay thế: sau **90 ngày** tự che email thành `a***@acme.com`, giữ tên công ty, subdomain, domain, lý do, thời điểm. Đã duyệt: giữ email cùng Workspace. Operator Audit chỉ lưu email đăng ký đã che (email Operator giữ đủ). Số ngày trong `.env`. |
| Q18 + Q14d | Trạng thái: **Chờ duyệt → Đang tạo → Đã duyệt / Bị từ chối**. Kẹt ở "Đang tạo" quá 10 phút → tự về Chờ duyệt. |
| Q21 | Email cho khách: đã nhận đăng ký · được duyệt (email mời Admin sẵn có, kèm địa chỉ site) · bị từ chối (lý do + link đăng ký lại, form điền sẵn). |
| Q27 | Sau khi nhập đúng mã, khách có **30 phút** để hoàn tất bước 3; trang hiện "Bạn có 30 phút để hoàn tất"; hết hạn thì form giữ nguyên dữ liệu, chỉ cần mã mới. |
| Q8 | Chống spam = giới hạn theo IP/email (Q24) + xác minh email + **Cloudflare Turnstile** (chạy ngầm) chỉ ở bước gửi mã. Turnstile lỗi → vẫn cho qua, giới hạn IP giảm từ 10 xuống 3 lần/giờ. (Đổi lại 06/12, trước đó là "không CAPTCHA".) |

## 3. Duyệt đăng ký (Operator)

| # | Quyết định |
|---|------------|
| Approve | Giành quyền (Chờ duyệt → Đang tạo, có điều kiện) rồi gọi `WorkspaceProvisioning.create`; thành công → Đã duyệt. |
| Q7 | Reject bắt buộc có lý do; khách nhận email (Q21). |
| Q12a | Tạo lỗi → về Chờ duyệt, giữ chỗ, Console hiện lỗi và bước lỗi, Operator Approve lại. |
| Q12b | Không báo lỗi nội bộ cho khách. |
| Q12c | Lỗi do subdomain/domain đã bị chiếm → Console gợi ý Reject với lý do soạn sẵn. |
| Q14a | Optimistic locking: người bấm trước thắng; người sau nhận "đã được [Operator] xử lý lúc …", màn hình tự cập nhật (HTTP 409). |
| Q14b | Lần bấm thua không ghi audit. |
| Q14c | Không làm "Operator khác đang xem". |
| Q26 | Danh sách luôn hiện tên công ty kèm subdomain và domain. |

## 4. Monitor tenant

| # | Quyết định |
|---|------------|
| 86 | Ô đếm: số Workspace theo trạng thái (Active / Suspended), số đăng ký đang chờ. |
| Q6a | Cột: Users (tài khoản Active, từ Workspace) · Requests/phút (TB 5 phút) · Error rate (5xx, 5 phút) · Users active 24 h · Jobs chờ (hiện tại) / lỗi (24 h) · AI calls hôm nay (giờ VN) · Storage (DB + object storage) · Last sync (thời điểm + kết quả). |
| Q6b | Tự làm mới 30 giây, tạm dừng khi tab ẩn; có nút Refresh, hiện "Cập nhật lúc …". |
| Q6c | Prometheus lỗi → cột metric "—" + banner; tên, site, trạng thái, users vẫn hiện; Suspend vẫn dùng được. |
| Q13a | Mọi cột sort được; mặc định: Đang lỗi → Tải cao → requests/phút giảm dần. |
| Q13b | 🔴 Đang lỗi: error rate > 5 % (5 phút) · job lỗi trong 24 h · đồng bộ cuối lỗi · đồng bộ cuối cũ hơn 24 h. 🟡 Tải cao: > 300 requests/phút · > 100 jobs chờ. Ngưỡng trong `.env`; rê chuột thấy lý do; Suspended không gắn nhãn. |
| Q13c | Lọc nhanh: Tất cả / Có vấn đề / Active / Suspended + tìm theo tên công ty hoặc subdomain. |
| 89 | Mỗi dòng có link Grafana "Tenant load" của Workspace. |

## 5. Suspend / Reactivate

| # | Quyết định |
|---|------------|
| Q5a | Lý do bắt buộc 1–500 ký tự cho cả suspend và reactivate. |
| Q5b | Danh sách chọn nhanh: Quá tải ảnh hưởng tenant khác · Sự cố bảo mật · Theo yêu cầu của công ty · Vi phạm điều khoản · Khác (bắt buộc ghi chú). |
| Q5c | Email báo mọi Admin công ty khi suspend / reactivate; Operator bỏ tick "gửi lý do cho khách" khi lý do nhạy cảm → email chỉ ghi "vì lý do vận hành". |
| Q5d | Người dùng Workspace bị suspend thấy trang thông báo rõ ràng (MSG150); Jira App cùng thông báo. |

## 6. Operator Audit

| # | Quyết định |
|---|------------|
| Q9a | Ghi: approve (cả lần thất bại), reject, suspend, reactivate, gửi lại email mời. Mỗi dòng: Operator (email), thời điểm, đối tượng, lý do, kết quả. Không ghi đăng nhập / xem trang. |
| Q9b | Mới nhất trước, 50 dòng/trang; lọc theo hành động, Operator, Workspace/đăng ký, khoảng thời gian; mở từ bảng Workspace thì lọc sẵn. |
| Q9c | Chỉ ghi thêm, không sửa/xoá (chặn ở database), lưu vĩnh viễn; nút **Export CSV** theo bộ lọc. |
| Q9d | Suspend / reactivate hiện thêm trong **Audit Log của Workspace** (lý do theo tick ở Q5c). |

## 7. Cần từ module khác (Required from other modules / Proposed shared changes)

| Module | Yêu cầu |
|--------|---------|
| platform (Hiếu) | `WorkspaceProvisioning.create` nhận thêm tên công ty · metric gắn nhãn Workspace + dashboard Grafana "Tenant load" · Caddy + `HostClassifier` phục vụ domain gốc · **site mới mở được ngay sau khi tạo** (wildcard hoặc on-demand TLS; wildcard còn tránh lộ subdomain qua CT log) · lệnh gửi lại email mời (`InvitationJobQueue`) · `suspend` / `reactivate` kèm lý do hoặc để Console ghi lý do |
| identity (Dương) | Thêm endpoint Console vào "Console list" (AC-001.29) |
| fe-foundation | Cây route cho domain gốc; trang "Workspace đang tạm ngừng" |
| jira-app | Thông báo Workspace đang tạm ngừng |
| dashboard-audit (Hải Anh) | Hiện suspend / reactivate trong Audit Log của Workspace |
| worker | Gửi email mới: mã xác minh, đã nhận đăng ký, bị từ chối, suspend, reactivate |

## Thu gọn phạm vi (06/12, C16)

Nguyên tắc: giữ mọi tính năng hội đồng hỏi và mọi điểm tiện cho khách; cắt những gì khách không thấy. Đã cắt
(để bản sau): **Cloudflare Turnstile** (Q8 quay về "không CAPTCHA"), **job che email sau 90 ngày** (Q29),
**Export CSV audit** (Q9c), **ghi suspend/reactivate vào Audit Log của tenant** (Q9d; email báo Admin vẫn giữ).

## Ngoài phạm vi
Form Operator tự tạo Workspace · trang giới thiệu sản phẩm ở `tsolve.io.vn/` · CAPTCHA ngoài bước gửi mã · bật/tắt worker, AI, job
theo Workspace (chỉ suspend/reactivate) · xoá hoặc export Workspace · đổi subdomain · "Operator khác đang xem" ·
đăng nhập Google khi đăng ký (chỉ xác minh email).
