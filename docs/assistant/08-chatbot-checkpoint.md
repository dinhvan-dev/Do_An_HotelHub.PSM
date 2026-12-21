# Trợ lý đặt phòng · 21/12/2026

## Phạm vi và cách chạy thử

Ứng dụng dùng Java 21, PostgreSQL, Redis, Kafka và giao diện React. Để thử ở máy phát triển, mở [trợ lý đặt phòng](http://localhost:5173/?assistant=open) và đăng nhập với vai trò khách. Cờ VITE_ASSISTANT_DEMO phải tắt khi kiểm tra API thật.

1. **Gemini** — Giới hạn mỗi lần gọi HTTP ở 18 giây, toàn lượt AI 25 giây và frontend 35 giây. Mặc định SDK chỉ thử một lần cho mỗi yêu cầu HTTP. Một lượt dùng công cụ có thể cần nhiều yêu cầu HTTP. Log chỉ ghi mã lượt gọi, thời gian và trạng thái công cụ.
2. **Tiếng Việt và dự phòng** — Xử lý trực tiếp các tiêu chí rõ ràng, giờ nhận và trả phòng, hạng phòng và danh mục. Khi Gemini bận, hết hạn mức, mất kết nối hoặc hết thời gian, giữ nguyên các tiêu chí đã xác nhận và đưa ra các nút hỏi tiếp. Yêu cầu vừa thất bại chưa được áp dụng. Lỗi dữ liệu, phân quyền và lưu trữ vẫn được báo riêng.
3. **Dữ liệu phòng** — Dùng dịch vụ kiểm tra phòng trống của hệ thống đặt phòng. Loại nhóm dữ liệu thử có mã HH100-T kèm đúng ba chữ số khỏi đề xuất, danh mục, chi tiết và việc tạo nháp mới của chatbot. Không xóa dữ liệu, không thay đổi danh mục chung. Lọc trước khi lấy tối đa tám lựa chọn theo giá cơ bản mỗi đêm.
4. **Ngữ cảnh** — Lưu ngày ở, khách, ngân sách, hạng phòng, hướng nhìn và loại giường trong dữ liệu JSON của hội thoại. Khách có thể đổi từng điều kiện hoặc chọn “Tìm lại từ đầu”. Không cần sửa cấu trúc bảng. Không tự gán số trẻ em bằng 0 khi khách mới cho biết số người lớn.
5. **Giao diện** — Hiển thị ba lựa chọn đầu, nút xem thêm, số phòng trống, hướng, cấu hình giường, diện tích và tiện nghi khi có dữ liệu. Tạm tính nhiều đêm theo giá cơ bản. Khi gửi lỗi có thể gửi lại hoặc mở trang tìm phòng.
6. **Đặt phòng** — Kiểm tra thời hạn bản nháp, hiển thị tiền cọc dự kiến, chuyển mã nháp sang trang đặt phòng. Chọn phòng khác giữ lại ngày ở và số khách. Giá và tình trạng phòng được kiểm tra lại. Khách tự xác nhận giao dịch.
7. **Kiểm thử** — Maven package chạy bộ kiểm thử tự động. GeminiLiveIT là bài riêng, cần RUN_GEMINI_LIVE=true, GEMINI_MODEL và GEMINI_API_KEY trong môi trường của tiến trình kiểm thử. Chỉ sử dụng câu hỏi và chính sách giả lập, có thể tiêu tốn hạn mức API. Không ghi khóa vào tài liệu hay dòng lệnh.

## Kịch bản nghiệm thu

- “Còn phòng nào cho 2 người lớn từ 15/01/2027 đến 17/01/2027, giá dưới 3 triệu mỗi đêm?” → hỏi số trẻ em. Chọn “Không có trẻ em” → lọc dưới 3.000.000 đồng mỗi đêm, giữ ngày và số khách. Dùng ngày tương lai khi kiểm tra lại.
- “Ngày mai ở 3 ngày 2 đêm, chỉ 2 người lớn, hướng biển, giường đôi” → tìm phòng theo giá tăng dần. “Mọi loại giường” → chỉ bỏ điều kiện giường. “Tối đa 1tr5” → lọc lại theo ngân sách mới.
- “Theo chính sách resort tôi cần trả phòng trước mấy giờ?” → đọc chính sách đã cấu hình tại backend.
- Chọn phòng → xem nháp → kiểm tra giá và số khách. Không có đơn hàng chỉ vì tạo nháp.

## Giới hạn

Trợ lý chỉ tra một phòng cho cả nhóm mỗi lượt. Câu hỏi tự do phức tạp vẫn phụ thuộc Gemini. Khi hỏi “rẻ hơn” mà chưa có mốc giá cụ thể, trợ lý hỏi lại ngân sách. Bộ lọc phòng mẫu dựa trên quy ước mã hiện có nên cần xem lại nếu đổi quy ước tạo dữ liệu thử.

## Kết quả kiểm tra cuối ngày 21/12/2026

| Phần | Kết quả |
| --- | --- |
| Maven package bằng Java 21 | Đạt 210/210, trong đó 116 bài thuộc module trợ lý. Không bỏ qua bài nào trong bộ mặc định. |
| Kiểm thử API có xác thực bằng MockMvc | Đạt luồng câu hỏi tiếng Việt, bổ sung số trẻ em, kiểm tra giá và số lượng, tạo và đọc bản nháp. Chưa phát sinh đơn từ thao tác tạo nháp. |
| Frontend | Build, lint, check:api, check:login, check:roles đều đạt. Kiểm tra trình duyệt với dữ liệu demo cho thẻ phòng và đường dẫn đặt phòng. |
| Bản JAR trên máy | Giao diện trả HTTP 200, đủ 7 route trợ lý qua proxy, đọc lịch sử khi chưa đăng nhập trả 401. |
| GeminiLiveIT độc lập | Một lần thành công sau 14,535 giây. Các lần khác vượt thời hạn 10 giây hoặc 18 giây. Lượt cuối nhận HTTP 503 sau 2,57 giây. Chưa thể xác nhận Gemini ổn định. |

Khi kiểm tra tiếp, đăng nhập tài khoản khách, chạy lại kịch bản đầu ở trên bằng API thật và kiểm tra một câu hỏi phức tạp cần Gemini. Theo dõi mã lỗi và thời gian phản hồi, không in nội dung khóa hoặc dữ liệu khách. Khi dịch vụ bên ngoài hết bận, chạy riêng GeminiLiveIT để xác nhận độ ổn định. Các log cục bộ nằm tại D:/Do_An/.local trong chat-package.log, chat-build.log, chat-lint.log, chat-live.log, chat-live-final.log và chat-live-recheck.log.
