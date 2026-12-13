# Kiến trúc và vận hành Booking Assistant

Tài liệu mô tả luồng hiện có sau Phase 7. Phạm vi kiểm chứng và kết quả chạy nằm trong [báo cáo Phase 7](07-testing.md).

## Kiến trúc trước và sau

| Thành phần | Tại thời điểm audit | Sau Phase 7 |
| --- | --- | --- |
| Gemini | Gọi đồng bộ từ Spring AI, văn bản của mô hình có thể đi tới UI | Executor hữu hạn, thời hạn toàn lượt gọi Gemini, JSON được kiểm tra và Java dựng phản hồi từ kết quả đã xác minh |
| Tool | Các công cụ đọc nghiệp vụ với trạng thái theo lượt | Danh sách cố định năm tool đọc, kiểm tra JSON/tham số trước khi chuyển tới Spring AI, giới hạn chung cho tool và lần tra cứu bổ sung từ bộ nhớ |
| Bộ nhớ | Cửa sổ theo số tin, có thể kèm kết quả phòng cũ | Lịch sử theo chủ sở hữu, giới hạn theo số tin và ký tự, lọc một số dạng dữ liệu riêng tư trước khi gửi, lưu tiêu chí tìm phòng riêng với giá và tình trạng phòng |
| Bản nháp | TTL Redis, URL chuyển ngày và loại phòng vào checkout | Tra cứu bản nháp PostgreSQL theo ID và chủ sở hữu, hết hạn theo TTL nghiệp vụ, hỗ trợ đọc chuyển đổi các bản nháp Redis cũ còn hạn |
| Xác nhận | Checkout thông thường tạo đơn từ giỏ | Khóa bản nháp và loại phòng, xác minh lựa chọn, giá và tồn kho, lưu Booking và liên kết bản nháp cùng transaction |

[Audit Phase 1](01-audit.md)

## Sơ đồ thành phần

```mermaid
flowchart LR
    UI["React · chat và checkout"] --> API["AssistantController · JWT GUEST"]
    API --> Service["AssistantService · rate limit và khóa lượt"]
    API --> Draft["BookingDraftService · chủ sở hữu và TTL"]
    Service --> Redis["Redis · giới hạn yêu cầu và khóa"]
    Service --> Flow["AssistantOrchestrator"]
    Flow --> Memory["ChatMemoryService · ngữ cảnh giới hạn"]
    Memory --> DB[("PostgreSQL · chat, bản nháp, booking")]
    Flow -->|Câu hỏi tự do| AI["GeminiAiClient · Spring AI"]
    AI <--> Gemini["Google Gemini"]
    AI --> Tools["ToolExecutor.Session · chỉ đọc"]
    Flow -->|Tra cứu trực tiếp| Tools
    Tools --> Property["Property · danh mục phòng"]
    Tools --> Policy["Tệp chính sách công khai"]
    Tools --> Booking["BookingService · tồn kho và giá"]
    Flow --> Assembler["Validator và ResponseAssembler"]
    Assembler --> UI
    Draft --> Booking
    Booking --> DB
    Booking --> Wallet["Billing · Ví HotelHub"]
    UI --> Payment["Billing API · tạo URL VNPAY"]
```

### Một lượt chat

```mermaid
sequenceDiagram
    participant Guest as Khách hàng
    participant API as Assistant API
    participant Memory as ChatMemoryService
    participant AI as Spring AI và Gemini
    participant Tools as ToolExecutor.Session
    participant App as Booking và Property
    Guest->>API: Tin nhắn và conversationId nếu có
    API->>Memory: Kiểm tra chủ sở hữu và đọc lịch sử
    Memory-->>API: Cặp tin gần nhất và tiêu chí đã lưu
    alt Câu gợi ý hoặc câu trả lời theo mẫu
        API->>API: Xác định tra cứu hoặc cập nhật tiêu chí
        opt Có thể tra cứu ngay
            API->>Tools: Tra danh mục, chính sách hoặc phòng trống
            Tools-->>API: Kết quả của lượt hiện tại
        end
    else Câu hỏi tự do
        API->>AI: System prompt, lịch sử đã lọc và tin nhắn đã lọc
        opt Cần dữ liệu HotelHub
            AI->>Tools: Tool đã đăng ký và tham số
            Tools->>App: Tra cứu với tham số hợp lệ
            App-->>Tools: Kết quả nghiệp vụ
            Tools-->>AI: Kết quả có cấu trúc
        end
        AI-->>API: Ý định, trường thiếu và cập nhật tiêu chí
    end
    API->>API: Kiểm tra tiêu chí và dựng phản hồi bằng Java
    API->>Memory: Lưu cặp tin và tiêu chí trong một transaction
    API-->>Guest: ChatResponse
```

`ChatMemoryService` kết thúc transaction đọc trước khi gọi Gemini và mở transaction khác lúc ghi. Giới hạn mặc định là 12 tin và 4.000 ký tự lịch sử, cộng tin hiện tại tối đa 2.000 ký tự trước khi lọc. `ToolExecutor.Session` tồn tại trong một lượt với tối đa 6 lần gọi. Mỗi tool nhận tối đa 4.096 ký tự JSON. Ngữ cảnh giữ vai trò USER/ASSISTANT và thứ tự thời gian. Tiêu chí được dùng lại qua nhiều lượt, còn thẻ phòng và hành động đặt phòng dựa trên kết quả tra cứu mới.

Giá, ID, số phòng trống và ảnh đến từ HotelHub. Khi Gemini trả JSON bất hợp lệ, Java dùng dữ liệu tool của lượt hiện tại nếu có hoặc đưa ra câu hỏi làm rõ. Mặc định Gemini trả JSON text. Với native schema bật thử nghiệm, nếu nhà cung cấp từ chối schema hoặc trả JSON sai trước khi có tool chạy, backend thử lại một lần ở chế độ JSON text trong cùng thời hạn. Sau khi HotelHub đã tra cứu phòng thành công, kết quả của lượt đó được dùng nếu lượt diễn giải tiếp theo của Gemini hết thời gian.

### Khi Gemini hết hạn mức

Ba câu gợi ý trên giao diện được xử lý trực tiếp qua `AssistantShortcuts`. Câu hỏi về hạng phòng đọc danh mục đang kinh doanh. Câu hỏi về giờ nhận và trả phòng đọc chính sách đã cấu hình. Sau khi khách nhập “Tìm phòng cho 2 người lớn”, trợ lý hỏi ngày ở và số trẻ em. Khách có thể trả lời theo mẫu `dd/MM/yyyy - dd/MM/yyyy, 0 trẻ em` với ngày hợp lệ và số trẻ em thực tế. Các lượt này vẫn dùng bộ nhớ, giới hạn yêu cầu và công cụ của HotelHub.

Một tin nhắn tự do có thể cần nhiều lượt gọi Gemini khi dùng công cụ. Nếu Gemini trả 429 ở bước tiếp theo, backend vẫn dùng kết quả tra cứu thành công hoặc rỗng của lượt hiện tại. Khi chưa có kết quả và Gemini báo hết lượt theo ngày, API trả HTTP 503 với mã `9020`. Nếu có thời gian chờ trong thông báo, tiến trình backend tạm dừng gọi Gemini đến hết khoảng đó. Trạng thái này nằm trong bộ nhớ của từng tiến trình. Các lỗi 429 tạm thời vẫn trả mã `9012`.

Kiểm tra hạn mức theo dự án và model trong [Google AI Studio](https://aistudio.google.com/rate-limit). [Google tính hạn mức theo dự án](https://aistudio.google.com/docs/rate-limits), nên thay khóa API trong cùng dự án không tăng số lượt.

### Xác nhận bản nháp

1. Khách bấm một thẻ phòng trong chat. API xác minh loại phòng và tạo bản nháp một phòng. Cùng `Idempotency-Key` và tài khoản trả về cùng bản nháp khi tiêu chí khớp.
2. Checkout tải bản nháp từ máy chủ, tra tồn kho và hiển thị giá hiện tại. Khách nhập thông tin lưu trú và chủ động chọn phương thức thanh toán.
3. Khi khách xác nhận, BookingService khóa bản nháp và loại phòng, kiểm tra chủ sở hữu, ngày ở, số khách, sức chứa và tồn kho. Tổng tính từ đơn giá hiện hành phải khớp `expectedTotal` đã hiển thị.
4. Booking và liên kết bản nháp cùng commit. Yêu cầu lặp của một bản nháp đã dùng trả lại đơn đã có. Luồng Ví dùng số tiền máy chủ tính và giữ khóa Ví đến khi transaction hoàn tất.
5. Đơn VNPAY vào trạng thái `PENDING`. Checkout chuyển sang đường dẫn thanh toán do Billing tạo cho chủ đơn. Số tiền đến từ Booking và luồng VNPAY xử lý kết quả thanh toán.

## API

Base URL local mặc định là `http://localhost:8081/hotelhub/api/v1/assistant`. Các API Assistant yêu cầu Bearer access token của tài khoản `GUEST`. ID chủ sở hữu lấy từ principal.

| Method | Path | Hành vi |
| --- | --- | --- |
| POST | `/chat` | Tạo hoặc tiếp tục hội thoại, trả `message`, `intent`, `rooms`, `actions`, `suggestedQuestions`, `missingFields` |
| GET | `/conversations?page=0` | Danh sách hội thoại của tài khoản, 20 mục/trang |
| GET | `/conversations/{id}/messages?page=0` | Lịch sử của chủ sở hữu, 50 tin/trang |
| DELETE | `/conversations/{id}` | Xóa hội thoại và tin nhắn của chủ sở hữu |
| POST | `/booking-drafts` | Tạo bản nháp theo loại phòng, ngày và số khách. Nhận header `Idempotency-Key` dạng UUID |
| GET | `/booking-drafts/{id}` | Xem bản nháp còn hạn hoặc xem `bookingId` nếu đã chuyển thành đơn |
| POST | `/booking-drafts/{id}/confirm` | Xác nhận với `confirmed`, `expectedTotal` và `booking`, trả chi tiết đơn |

API Booking và Billing dùng trong checkout gồm `GET /api/v1/bookings/availability`, `GET /api/v1/bookings/my/{id}` và `POST /api/v1/billing/vnpay/create-payment-url`. Các đường dẫn này cũng đặt sau context path `/hotelhub`.

### Ví dụ request và response

Khách đưa ngày ở trước khi xác nhận số người lớn và trẻ em.

```json
{"message":"Tôi muốn nhận phòng 20/12/2026 và trả phòng 22/12/2026."}
```

```json
{
  "success": true,
  "code": 200,
  "message": "Thao tác thành công",
  "data": {
    "conversationId": "739a8be2-16f8-47bb-ab32-fc926532a417",
    "message": "Bạn vui lòng cho tôi biết số người lớn, số trẻ em (0 nếu không có) để kiểm tra phòng trống nhé.",
    "intent": "SEARCH_ROOM",
    "rooms": [],
    "actions": [],
    "suggestedQuestions": [],
    "missingFields": ["ADULTS", "CHILDREN"]
  },
  "timestamp": "2026-12-13T08:00:00Z"
}
```

Body xác nhận mẫu dùng `roomTypeId`, số khách và ngày ở của bản nháp. `expectedTotal` lấy từ số tiền đã hiển thị trong checkout.

```json
{
  "confirmed": true,
  "expectedTotal": 3200000,
  "booking": {
    "checkInDate": "2026-12-20",
    "checkOutDate": "2026-12-22",
    "fullName": "Khách thử nghiệm",
    "phoneNumber": "0900000000",
    "paymentMethod": "VN_PAY",
    "items": [{"roomTypeId":"type-from-draft","quantity":1,"adults":2,"children":0}]
  }
}
```

Hồ sơ lưu trú lần đầu cần thêm `idType` và `idNumber` trong biểu mẫu checkout. Giá thay đổi trả HTTP 409 và mã `9017`. Tồn kho hết trả HTTP 409 và mã `3004`. Bản nháp không tìm thấy theo quyền sở hữu hoặc đã hết hạn trả mã `9006`. Tra cứu và hủy đơn theo tài khoản trả HTTP 404 với mã `3001` khi tài khoản không sở hữu đơn.

## Cấu hình và chạy

| Cấu hình | Mặc định hoặc mục đích |
| --- | --- |
| `GEMINI_API_KEY`, `GEMINI_MODEL` | Khóa qua môi trường và tên model của tài khoản. Key dùng cho backend |
| `GEMINI_TEMPERATURE` | 0,3 |
| `GEMINI_HTTP_TIMEOUT`, `GEMINI_MAX_ATTEMPTS` | 18 giây mỗi lần và tối đa 2 lần cho nhóm lỗi 5xx cấu hình trong SDK |
| `spring.ai.google.genai.chat.options.thinking-level` | Có thể đặt mức suy luận theo cấu hình Spring AI. Với `gemini-3.5-flash`, Assistant dùng `LOW` khi chưa đặt tường minh |
| `ASSISTANT_REQUEST_TIMEOUT` | 45 giây chờ Gemini. Phiên dùng cùng ngân sách thời gian tại các điểm kiểm tra tool |
| `ASSISTANT_MAX_CONCURRENT_REQUESTS`, `ASSISTANT_MAX_TOOL_CALLS` | 8 worker Gemini và 6 lần gọi tool mỗi lượt |
| `ASSISTANT_HISTORY_LIMIT`, `ASSISTANT_HISTORY_MAX_CHARS` | 12 tin, 4.000 ký tự |
| `ASSISTANT_NATIVE_STRUCTURED_OUTPUT` | `false`, bật để dùng thử JSON Schema của provider |
| `hotelhub.assistant.requests-per-minute`, `hotelhub.assistant.draft-ttl-minutes` | 10 yêu cầu/phút/tài khoản, bản nháp 15 phút |
| `hotelhub.assistant.prompt-location`, `hotelhub.assistant.policy-location` | Resource UTF-8 cho system prompt và tài liệu chính sách công khai |

1. Chạy PostgreSQL, Redis và hạ tầng chung của HotelHub. Cấu hình kết nối và JWT theo README. Dùng database kiểm thử riêng khi chạy integration. [Hướng dẫn Docker](../../docker/README.md)
2. Cấu hình hai biến Gemini trên môi trường backend. Tại thư mục Maven module `HotelHub`, chạy `mvnw.cmd spring-boot:run` trên Windows hoặc `./mvnw spring-boot:run` trên Linux/macOS.
3. Trong repo frontend, chạy `npm ci` và `npm run dev`. Mở frontend bằng tài khoản khách và dùng trợ lý từ giao diện đặt phòng. Các lệnh kiểm thử dùng khóa Gemini giả và các stub được nêu trong [báo cáo](07-testing.md).
4. Profile `prod` cần các bảng hội thoại và tin nhắn trong schema hiện có, đồng thời áp dụng [DDL bản nháp](../../HotelHub/src/main/resources/db/assistant-booking-drafts.sql) trước khi backend validate schema.

Tắt log nội dung prompt, completion, lỗi quan sát mô hình và nội dung tool trong cấu hình chuẩn. Backend ghi mã lỗi và metadata để chẩn đoán. Chỉ dùng resource chính sách đã được duyệt để công bố cho khách. [Spring AI Observability](https://docs.spring.io/spring-ai/reference/observability/)
