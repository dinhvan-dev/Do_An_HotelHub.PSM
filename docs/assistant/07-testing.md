# Phase 7 — Kiểm thử AI Assistant

**Ngày kiểm thử** 13/12/2026

Phạm vi gồm API chat, lịch sử, tool chỉ đọc, JSON trả về, bản nháp, checkout của khách, thanh toán Ví và bước tạo liên kết VNPAY. Xem [kiến trúc và hợp đồng API](02-technical.md) và [22 kịch bản của Master Prompt](../master_prompt.md#12-kiểm-thử).

## Kết quả đã chạy

| Lượt chạy | Kết quả |
| --- | --- |
| Baseline Maven cho `ToolExecutorTest,GeminiAiClientTest` | 12 test đạt. Log nền xuất hiện `MethodToolCallback -- Conversion from JSON failed` và stack trace khi xử lý JSON lỗi |
| Maven cho 7 lớp test hồi quy Assistant, Booking và Ví | 49 test đạt, 0 lỗi, 0 bỏ qua |
| Maven offline `clean verify` | 143 test đạt, 0 lỗi, 0 bỏ qua. Trong đó module Assistant có 82 test ở 11 lớp. Build JAR thành công |
| Smoke test JAR trên loopback | JAR khởi động và đăng ký đủ 7 route Assistant trong OpenAPI. Request lịch sử không có token trả HTTP 401, API phòng trống công khai trả thành công |
| Frontend `npm run build` và `npm run lint` | Cả hai thoát mã 0 |
| Frontend `npm run check:api`, `check:roles` và `check:login` | Cả ba thoát mã 0 |

Maven chạy với Java 21, PostgreSQL và Redis cục bộ. Các test luồng ứng dụng dùng Gemini mô phỏng. Bài tương thích dùng máy chủ HTTP cục bộ với Spring AI và Google GenAI SDK thật, cùng khóa tổng hợp. MockMvc kiểm tra API JWT bằng dữ liệu test được dọn sau lượt chạy. Kiểm tra VNPAY tạo URL ký số và bản ghi chờ với cấu hình test. Maven lưu kết quả từng lớp trong `target/surefire-reports/`.

Lượt smoke test đầu dừng ở phép đếm vì harness đặt 6 route. Lượt chạy lại đối chiếu từng cặp đường dẫn và HTTP method trong OpenAPI, sau đó chạy cả hai request HTTP.

### Chạy lại

Từ thư mục Maven module trên máy có Java 21, PostgreSQL và Redis kiểm thử.

```powershell
$env:GEMINI_API_KEY = 'synthetic-test-key'
$env:GEMINI_MODEL = 'gemini-3.5-flash'
.\mvnw.cmd -B -ntp clean verify
```

Từ thư mục repo frontend sau khi cài dependency.

```powershell
npm run build
npm run lint
npm run check:api
npm run check:roles
npm run check:login
```

## Ma trận Master Prompt

| # | Kịch bản | Bài kiểm thử chính và kết quả kiểm tra |
| --- | --- | --- |
| 1 | Chào hỏi | `AssistantOrchestratorTest` trả lời chào và danh sách phòng/action rỗng |
| 2 | Thiếu ngày nhận | `AssistantOrchestratorTest` chỉ yêu cầu bổ sung ngày nhận |
| 3 | Thiếu số khách | `AssistantOrchestratorTest` và `ChatMemoryIntegrationTest` xác nhận hai trường số khách |
| 4 | Tìm phòng đủ thông tin | `ToolExecutorTest` và `AssistantCatalogIntegrationTest` kiểm tra callback, thẻ phòng và payload đặt phòng |
| 5 | Không có phòng phù hợp | `ToolExecutorTest` kiểm tra `EMPTY`. `AssistantOrchestratorTest` kiểm tra thông báo riêng cho lỗi dịch vụ |
| 6 | Ngày trả trước ngày nhận | `RoomSearchToolTest` từ chối trước khi gọi nghiệp vụ |
| 7 | Lọc theo ngân sách | `RoomSearchToolTest` và `ToolExecutorTest` kiểm tra truyền số tiền và loại phòng vượt ngân sách |
| 8 | Lọc theo hướng | `RoomSearchToolTest` và `ToolExecutorTest` kiểm tra hướng nhìn và giá trị ngoài enum |
| 9 | Chi tiết phòng | `RoomDetailToolTest` kiểm tra tra ID chính xác và chỉ dùng phòng/hạng đang kinh doanh |
| 10 | Chính sách | `ToolExecutorTest` đọc resource thật. `AssistantOrchestratorTest` giữ phản hồi chính sách khi JSON của Gemini lỗi |
| 11 | Hội thoại nhiều lượt | `ChatMemoryIntegrationTest` giữ tiêu chí qua cửa sổ lịch sử và cập nhật/xóa từng trường |
| 12 | Hai khách chat đồng thời | `ChatMemoryIntegrationTest` giữ riêng tin nhắn và ngân sách, chặn ghi đè lượt cũ |
| 13 | Quá giới hạn tool | `ToolExecutorTest` kiểm tra trước thao tác nghiệp vụ, cả batch Spring AI và lần tìm bổ sung từ bộ nhớ |
| 14 | Gemini timeout | `GeminiAiClientTest` kiểm tra ngắt tác vụ và mã timeout. `ChatMemoryIntegrationTest` xác nhận danh sách hội thoại vẫn rỗng khi lượt đầu lỗi |
| 15 | JSON Gemini không hợp lệ | `AiResponseValidatorTest` và `GeminiToolCompatibilityTest` kiểm tra từ chối, fallback và giữ kết quả tool hợp lệ |
| 16 | ID phòng do Gemini tự tạo | `AssistantOrchestratorTest` kiểm tra ID thiếu xác minh bị loại khỏi thẻ phòng, action và tiêu chí đã lưu |
| 17 | Truy cập ngoài quyền sở hữu | `ChatMemoryIntegrationTest`, `BookingDraftIntegrationTest`, `GuestBookingAuthorizationTest` kiểm tra chat, bản nháp, Booking và URL thanh toán |
| 18 | Tạo Booking Draft | `BookingDraftIntegrationTest` kiểm tra giá/cọc thật từ inventory test và replay theo header |
| 19 | Draft hết hạn | `BookingDraftIntegrationTest` từ chối bản nháp đang mở hết hạn và vẫn trả đơn đã tạo khi replay |
| 20 | Hết phòng lúc xác nhận | `BookingDraftIntegrationTest` xác nhận lại tồn kho trong transaction sau khi đơn khác đã chiếm phòng |
| 21 | Xác nhận nhiều lần | `BookingDraftIntegrationTest` kiểm tra một đơn khi hai yêu cầu đồng thời và một lần trừ Ví |
| 22 | Prompt Injection | `AssistantOrchestratorTest` dùng output mô phỏng vi phạm cấu trúc để kiểm tra lọc nội dung và action. `ToolExecutorTest` kiểm tra hợp đồng tham số và danh sách tool chỉ đọc |

## Phát hiện và chỉnh sửa

| Khu vực | Hành vi kiểm tra và thay đổi |
| --- | --- |
| Tool JSON | Log nền của Spring AI ghi stack trace khi chuyển đổi JSON lỗi. `ToolExecutor` kiểm tra JSON object, field/type theo schema, trường trùng, nội dung theo sau và kích thước trước khi gọi converter. Tham số bị từ chối vẫn tính một lần vào hạn mức của lượt. |
| Dữ liệu đưa vào Gemini | Trước đây tin người dùng và lịch sử đi nguyên văn vào model. `AssistantTextPrivacy` lọc một số định dạng email, số điện thoại, số giấy tờ, dãy số thanh toán và credential phổ biến khỏi phần gửi Gemini. Lịch sử đầy đủ vẫn nằm trong phạm vi truy cập của chủ hộp thoại. |
| Phản hồi và log | Model output có trường hoặc action ngoài hợp đồng bị loại. Log lỗi provider ghi mã và trạng thái, test dùng marker tổng hợp để kiểm tra raw error không lọt ra. Cấu hình tắt ghi nội dung prompt, completion và tool trong observability. |
| Tra cứu Booking | Lookup và hủy theo tài khoản truy vấn với cả ID đơn và ID khách. API trả cùng mã 404 cho đơn ngoài quyền hoặc không tồn tại. Luồng hủy giữ khóa hàng trong transaction. |
| Thanh toán VNPAY | Yêu cầu tạo URL của tài khoản khác trả mã không tìm thấy đơn và không tạo phiên thanh toán. Kiểm thử với JWT xác nhận chủ đơn nhận được URL sandbox có chữ ký và số tiền đúng. |
| Chống trùng | Kiểm thử với PostgreSQL/Redis xác nhận hai yêu cầu hoàn thành một Booking, cùng `bookingId`. Đổi giá, hết phòng và Ví thiếu tiền không để lại Booking hoặc liên kết xác nhận dở dang. |

File mới của Phase 7 gồm `AssistantTextPrivacy.java`, `AssistantTextPrivacyTest.java` và hai tài liệu trong `docs/assistant/`. Các chỉnh sửa nghiệp vụ tập trung ở `AssistantOrchestrator`, `ChatMemoryService`, `ToolExecutor`, cấu hình Spring AI, truy vấn Booking theo chủ sở hữu và bước cấp URL VNPAY. Các lớp kiểm thử liên quan có thêm kịch bản hồi quy.

## Giới hạn kiểm chứng

- Lượt chạy này dùng Gemini mô phỏng để kiểm tra Java xử lý các tình huống khác nhau. Chất lượng hiểu ngôn ngữ và độ trễ của Gemini thật cần một lượt nghiệm thu riêng.
- Liên kết VNPAY ký số được tạo cục bộ bằng cấu hình test. Kịch bản Assistant chưa đi qua thao tác trả tiền trên cổng VNPAY và callback thật. Frontend được kiểm tra bằng build, lint và script hợp đồng. Luồng trình duyệt chưa chạy trong lượt này.
- Bộ lọc ký tự bao phủ các định dạng đã kiểm tra. Dữ liệu viết theo cách khác vẫn cần chính sách nhập liệu và bảo vệ dữ liệu tại nguồn. Tin gốc trong lịch sử tuân theo quyền sở hữu và thao tác xóa hội thoại.
- Các chức năng cần phát triển tiếp gồm tra cứu đơn đã xác thực ngay trong chat và phân bổ nhiều phòng từ một yêu cầu. Kiểm chứng Phase 7 tập trung vào phạm vi đã triển khai.
