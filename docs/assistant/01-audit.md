# Phase 1 — Audit AI Assistant HotelHub & Resort

**Ngày kiểm tra** 12/12/2026

**Phạm vi** Toàn bộ Java trong `com.hotelhub.assistant`, tài nguyên prompt, cấu hình Maven và Spring, các đường gọi qua Booking, Property, Guest, Billing, Security, Common và frontend khách hàng. Mốc công việc lấy từ [Master Prompt](../master_prompt.md#phase-1--audit).

## Kết luận

Assistant đã có API dành cho khách, lịch sử hội thoại, năm công cụ đọc dữ liệu, thẻ gợi ý phòng và luồng chuyển bản nháp sang checkout. Điểm cần ưu tiên là kiểm soát phần **văn bản trả lời** bằng dữ liệu backend, lưu tiêu chí tìm phòng qua nhiều lượt và chẩn đoán được lỗi Gemini. Kiểm tra sức chứa của trợ lý cần đồng nhất với checkout. Môi trường production cần chuẩn bị schema của hai bảng hội thoại trước khi khởi động nếu các bảng chưa tồn tại.

Baseline lần này gồm **52 unit test backend đạt**, ba lệnh kiểm tra frontend đạt và ba kiểm tra HTTP cục bộ. Các kết quả này xác nhận được các phần nêu trong mục kiểm chứng. Gọi Gemini có đăng nhập và xác nhận đặt phòng từ UI chưa được chạy lại trong audit.

## 1. Kiến trúc và luồng hiện tại

```mermaid
flowchart TD
    Guest["Frontend khách"] --> API["AssistantController"]
    API --> Chat["AssistantServiceImpl"]
    API --> History["ChatMemoryService"]
    API --> Draft["BookingDraftService"]
    Chat --> Redis["Redis: rate limit, khóa theo chủ sở hữu"]
    Chat --> Flow["AssistantOrchestrator"]
    Flow --> History
    History --> Postgres["PostgreSQL: hội thoại và tin nhắn"]
    Flow --> Gemini["GeminiAiClient / Spring AI"]
    Gemini --> Tools["ToolExecutor.Session"]
    Tools --> Catalog["Property: hạng, loại phòng"]
    Tools --> Availability["BookingService: phòng trống"]
    Tools --> Policy["Tệp chính sách"]
    Draft --> Availability
    Draft --> DraftRedis["Redis: bản nháp theo chủ sở hữu và TTL"]
    Flow --> Response["ChatResponse và PREPARE_BOOKING_DRAFT"]
    Response --> Guest
    Guest --> Checkout["Checkout hiện có"]
```

| Bước | Hành vi trong mã hiện tại |
| --- | --- |
| Xác thực | `AssistantController` yêu cầu vai trò `GUEST`. `ownerId` lấy từ `CustomUserDetails`; DTO chat chỉ nhận `message` và `conversationId`. |
| Tiếp nhận chat | `AssistantServiceImpl` kiểm tra nội dung và độ dài ID, tính rate limit theo tài khoản, rồi khóa theo tài khoản. Hội thoại mới được ghi trước khi gọi Gemini. Xóa hội thoại dùng cùng khóa. |
| Chuẩn bị ngữ cảnh | `ChatMemoryService` kiểm tra hội thoại theo cả ID và chủ sở hữu. Lịch sử gần nhất mặc định 12 tin, đổi thứ tự sang cũ đến mới và có thể kèm tóm tắt tra cứu cũ. Orchestrator tạo một `Session` cho mỗi lượt và thêm ngày hiện tại theo `Asia/Ho_Chi_Minh` vào system prompt. |
| Gọi Gemini và tool | `GeminiAiClient` gọi đồng bộ qua `ChatClient` với prompt, lịch sử, tin nhắn và đối tượng session. Spring AI điều phối vòng gọi tool. `Session` giữ trạng thái và kết quả lần tra phòng gần nhất trong lượt hiện tại. |
| Tổng hợp và lưu | Java dựng thẻ phòng và action từ kết quả tra cứu, tạo thông báo riêng khi kết quả rỗng hoặc tra cứu lỗi. Khi có phòng phù hợp, phần văn bản của Gemini vẫn được nối vào câu trả lời. Tin khách và tin trợ lý được lưu cùng transaction sau khi có phản hồi. Các transaction đọc/ghi thuộc `ChatMemoryService`, tách khỏi thời gian chờ Gemini. |
| Tạo bản nháp và checkout | Khách bấm action để tạo bản nháp. Backend xác thực thông tin, tra lại loại phòng và ghi bản nháp vào Redis. UI mở `/booking` với loại phòng, ngày và số khách. Checkout đọc tình trạng phòng lại và tạo booking qua nghiệp vụ hiện có khi khách xác nhận. |

Nguồn mã [Controller](../../HotelHub/src/main/java/com/hotelhub/assistant/controller/AssistantController.java#L22), [AssistantServiceImpl](../../HotelHub/src/main/java/com/hotelhub/assistant/service/AssistantServiceImpl.java#L25), [Orchestrator](../../HotelHub/src/main/java/com/hotelhub/assistant/service/AssistantOrchestrator.java#L32), [ChatMemoryService](../../HotelHub/src/main/java/com/hotelhub/assistant/service/ChatMemoryService.java#L31), [GeminiAiClient](../../HotelHub/src/main/java/com/hotelhub/assistant/client/GeminiAiClient.java#L19) và [frontend checkout](../../../hotelhub-frontend/src/pages/BookingPage.tsx#L42). Cơ chế chạy tool được đối chiếu với [Spring AI Tool Calling](https://docs.spring.io/spring-ai/reference/1.1/api/tools.html#_framework_controlled_tool_execution).

### Hợp đồng API hiện tại

Base path của server là `/hotelhub/api/v1/assistant`. Frontend dùng client chung có base `/hotelhub` và Bearer JWT.

| Method và path sau base | Hành vi |
| --- | --- |
| `POST /chat` | Tạo hoặc tiếp tục hội thoại. Trả `ApiResponse<ChatResponse>` với `conversationId`, `message`, `rooms`, `actions`. |
| `GET /conversations?page=0` | Danh sách của chủ sở hữu, 20 mục mỗi trang. |
| `GET /conversations/{id}/messages?page=0` | Sau khi kiểm tra quyền sở hữu, trả tối đa 50 tin mới nhất mỗi trang. |
| `DELETE /conversations/{id}` | Xóa tin nhắn và hội thoại của chủ sở hữu. |
| `POST /booking-drafts` | Tạo bản nháp từ `roomTypeId`, ngày ở và số khách. Tiếp nhận yêu cầu có tính rate limit. |
| `GET /booking-drafts/{id}` | Đọc bản nháp còn hạn theo chủ sở hữu. UI hiện sử dụng kết quả từ POST để đi tiếp. |

`PREPARE_BOOKING_DRAFT` là mã action frontend đang nhận. Payload chứa `roomTypeId`. Bản nháp hiện ước tính giá cơ bản cho một phòng, có TTL mặc định 15 phút. Checkout tự kiểm tra tồn kho và giá. Các DTO API trong `assistant/dto` hiện là class Lombok và cần được giữ tương thích khi mở rộng hợp đồng. [AssistantController](../../HotelHub/src/main/java/com/hotelhub/assistant/controller/AssistantController.java#L37) · [BookingDraftService](../../HotelHub/src/main/java/com/hotelhub/assistant/service/BookingDraftService.java#L31) · [AssistantChat](../../../hotelhub-frontend/src/features/assistant/AssistantChat.tsx#L299)

## 2. Dependency và cấu hình

| Thành phần | Phiên bản hoặc thiết lập đối chiếu được |
| --- | --- |
| Java và Spring Boot | Java 21 qua `release`, Boot parent 3.5.16. |
| Spring AI và Gemini | BOM 1.1.8, starter `spring-ai-starter-model-google-genai`. Classpath kiểm thử resolve các module Spring AI ở 1.1.8 và Google GenAI SDK 1.37.0. |
| PostgreSQL | JDBC 42.7.11, Spring Data JPA 3.5.13, Hibernate 6.6.53.Final trên classpath kiểm thử. |
| Redis và Redisson | Redisson 3.50.0 với adapter Spring Data 3.5. Module dùng trực tiếp Redisson cho giới hạn, khóa và TTL bản nháp. |
| Bảo mật và công cụ build | Spring Security 6.5.11, JJWT 0.11.5, Lombok 1.18.30, MapStruct 1.6.3, springdoc 2.8.15. |
| Frontend | React 19, Vite 8, Axios, TanStack Query và React Router. Chế độ mẫu được giới hạn ở development bằng `VITE_ASSISTANT_DEMO`. |

`application.yaml` chọn `google-genai`, lấy key và model qua `GEMINI_API_KEY` / `GEMINI_MODEL`, đặt temperature 0.3, và có thể nạp `.env` ở thư mục chạy hoặc thư mục module. Tên model quan sát trong `.env` cục bộ là `gemini-3.5-flash`; classpath và cấu hình này chưa xác nhận quyền gọi model hoặc tương thích tool loop với tài khoản triển khai. `AiProperties` có mặc định 2.000 ký tự, 12 tin lịch sử, 10 yêu cầu/phút và TTL bản nháp 15 phút. Giới hạn 6 tool calls đang nằm trong Java. Frontend đặt timeout chat 60 giây. Chưa thấy ngân sách thời gian toàn lượt hay retry dành riêng cho Assistant được cấu hình trong repo. Timeout Redis trong YAML áp dụng cho Redis. [pom.xml](../../HotelHub/pom.xml#L27) · [application.yaml](../../HotelHub/src/main/resources/application.yaml#L10) · [AiProperties](../../HotelHub/src/main/java/com/hotelhub/assistant/config/AiProperties.java#L6) · [assistantApi.ts](../../../hotelhub-frontend/src/features/assistant/assistantApi.ts#L12)

Spring AI 1.1 có tùy chọn điều phối tool và hỗ trợ các cấu hình riêng cho Gemini. Việc xác nhận structured extraction và function calling trên model đang triển khai cần một smoke test riêng. Cần xác thực cả ý nghĩa của trường dữ liệu bằng Java khi nhận JSON đúng schema. [Spring AI Google GenAI Chat](https://docs.spring.io/spring-ai/reference/1.1/api/chat/google-genai-chat.html) · [Gemini Structured Output](https://ai.google.dev/gemini-api/docs/structured-output#best-practices)

## 3. Chức năng đã có và phần còn thiếu

| Nghiệp vụ | Đã có | Phần còn thiếu hoặc chưa xác nhận |
| --- | --- | --- |
| Hỏi đáp và luồng nhiều lượt | System prompt ngoài Java, ngày giờ Việt Nam và lịch sử dạng tin nhắn. | Ý định, trường thiếu và tiêu chí đã xác nhận chưa thành trạng thái Java. Chưa có kiểm thử tự động cho lượt thiếu số khách rồi bổ sung ở lượt sau. |
| Tìm phòng, giá và hình ảnh | Dùng `BookingService.checkAvailability` và DTO có giá cơ bản, ảnh đại diện, tiện nghi, hướng nhìn loại phòng, sức chứa và số lượng còn trống. Lọc ngày, số khách, ngân sách, hạng và hướng nhìn cho một phòng. | Quy tắc sức chứa lệch checkout. Cần hành vi rõ cho ID hạng không hợp lệ, hướng nhìn phòng vật lý và so sánh nhiều lượt tra cứu. |
| Hạng phòng, loại phòng và chi tiết | `getRoomCategories`, `getRoomTypes` và `getRoomDetails` nối với Property. Catalog loại phòng đang giới hạn 20, catalog hạng giới hạn 30. | Công cụ loại phòng chưa có phân trang hoặc tiêu chí lọc. Chi tiết dùng quét danh mục active và trả `null` khi không tìm thấy. So sánh có cấu trúc chưa triển khai. |
| Chính sách và dịch vụ resort | `getHotelPolicy` đọc tệp nội bộ về giờ mặc định và hướng dẫn đặt phòng/hủy đơn. | Chưa có nguồn nghiệp vụ đã duyệt cho các câu trả lời chi tiết về hủy, trẻ em và dịch vụ resort. Dữ liệu giới thiệu trên frontend cần được thẩm định trước khi dùng làm chính sách hoặc thông tin còn chỗ. |
| Quyền và lịch sử | Các truy cập hội thoại được giới hạn theo owner; danh sách và tin nhắn phân trang; draft Redis được phân vùng theo owner. | Thiếu test Assistant cho hai chủ sở hữu khác nhau, xác thực quyền và đọc bản nháp hết hạn. Lịch sử tải lại trả text và role/date, phần cards/actions chỉ có trong phản hồi chat hiện thời. |
| Booking | Tạo và đọc draft, công cụ tìm phòng chỉ đọc, action dẫn sang checkout đang hoạt động ở mức hợp đồng. | Chưa có ý định tra cứu booking trong assistant. Chưa có cơ chế xác nhận một lần gắn với `draftId`. Đặt nhiều phòng qua assistant cần quy tắc phân bổ riêng dù checkout đã có danh sách phòng. |
| Định dạng và lỗi | Phản hồi bọc `ApiResponse`, thẻ phòng/action từ Java, mã lỗi doanh nghiệp, UI có loading và hiển thị lỗi. | Chưa có Structured Output, validator nghiệp vụ cho văn bản, telemetry cho tool/provider hay thông báo UI riêng cho timeout. |

### Điểm nối nghiệp vụ cần giữ

- **Booking và Property.** `BookingServiceImpl.checkAvailability` dùng danh sách loại/hạng đang hoạt động, loại bỏ phòng vật lý đang bảo trì, xét đơn trùng khoảng lưu trú và tính số lượng theo loại phòng. Checkout lấy lại tồn kho và giá, dùng khóa Redisson và transaction để tạo đơn. Khi thay đổi tiêu chí tìm kiếm, giữ nguồn tính tồn kho và giá tại đây. [BookingServiceImpl](../../HotelHub/src/main/java/com/hotelhub/booking/service/BookingServiceImpl.java#L1019) · [BookingItemRepository](../../HotelHub/src/main/java/com/hotelhub/booking/repository/BookingItemRepository.java#L25) · [RoomTypeRepository](../../HotelHub/src/main/java/com/hotelhub/property/repository/RoomTypeRepository.java#L55) · [RoomCategoryServiceImpl](../../HotelHub/src/main/java/com/hotelhub/property/service/RoomCategoryServiceImpl.java#L98)
- **Guest, Billing và quyền.** Checkout dùng principal để tìm hoặc liên kết hồ sơ khách, rồi giữ luồng ví/VNPAY của ứng dụng. Nếu về sau thêm tra cứu booking, `getMyBookingById` đã có kiểm tra chủ hồ sơ khách và là điểm để tái sử dụng. Năm tool đưa vào Gemini chỉ đọc dữ liệu. Việc tra cứu theo ID phải tiếp tục xác minh quyền trên đối tượng. [BookingController](../../HotelHub/src/main/java/com/hotelhub/booking/controller/BookingController.java#L42) · [BookingServiceImpl](../../HotelHub/src/main/java/com/hotelhub/booking/service/BookingServiceImpl.java#L488) · [GuestServiceImpl](../../HotelHub/src/main/java/com/hotelhub/guest/service/GuestServiceImpl.java#L247) · [OWASP API1](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/)

## 4. Phát hiện và mức ưu tiên

**P1** cần giải quyết để nghiệm thu ổn định hoặc trước khi triển khai production. **P2** gây sai kết quả hoặc khó bảo trì ở các tình huống đã nêu. Điều kiện và mức xác nhận được ghi theo từng phát hiện.

| Mức | Bằng chứng và tác động | Tiêu chí kiểm chứng khi sửa |
| --- | --- | --- |
| P1 · Văn bản thiếu ràng buộc | Orchestrator đưa nội dung Gemini vào `message`, kể cả khi Gemini chưa tra cứu. Khi có phòng, câu do Gemini viết có thể mâu thuẫn với cards. Prompt chỉ dẫn cách ứng xử; Java hiện chưa đối chiếu các nhận định về phòng, giá và tiện nghi. Đây là khoảng trống trong mã; audit chưa tái hiện một phản hồi Gemini sai cụ thể. [Orchestrator](../../HotelHub/src/main/java/com/hotelhub/assistant/service/AssistantOrchestrator.java#L37) | Nếu thiếu dữ liệu thì hỏi trường thiếu. Nếu có dữ liệu thì giá, tên, số lượng và tiện nghi trong văn bản và cards cùng xuất phát từ kết quả Java. Phản hồi lỗi có nội dung ổn định. |
| P1 · Timeout khó chẩn đoán | Chat chạy đồng bộ, khóa theo owner trong lúc chờ và frontend chờ 60 giây. `GeminiAiClient` bọc mọi `RuntimeException` thành `9004/502`; handler chỉ ghi mã và message chung. Lỗi Axios không có response đi qua nhánh mạng. Đây là nguyên nhân khó phân loại thông báo đỏ trước đây; chưa có bằng chứng xác định lỗi upstream của lượt cụ thể. [GeminiAiClient](../../HotelHub/src/main/java/com/hotelhub/assistant/client/GeminiAiClient.java#L19) · [GlobalExceptionHandler](../../HotelHub/src/main/java/com/hotelhub/common/exception/GlobalExceptionHandler.java#L28) · [AssistantChat](../../../hotelhub-frontend/src/features/assistant/AssistantChat.tsx#L48) | Có deadline toàn lượt nhỏ hơn timeout giao diện, giới hạn retry và log theo request gồm thời gian, loại lỗi và trạng thái tool/provider. Log chỉ gồm metadata đã lọc. UI phân biệt timeout với kết nối và lỗi nghiệp vụ. |
| P1 · Hai quy tắc sức chứa | Assistant áp thêm `children <= extraChildrenAllowed`. Checkout Java và bộ lọc UI dùng tổng khách so với tổng sức chứa. Với sức chứa cơ bản 3 và hai giới hạn thêm đều bằng 0, nhóm 2 người lớn + 1 trẻ em vượt bộ lọc Assistant dù qua điều kiện tổng của checkout. Đây là sai lệch xác nhận từ công thức. [RoomSearchTool](../../HotelHub/src/main/java/com/hotelhub/assistant/tool/RoomSearchTool.java#L42) · [BookingServiceImpl](../../HotelHub/src/main/java/com/hotelhub/booking/service/BookingServiceImpl.java#L293) · [roomSelection.ts](../../../hotelhub-frontend/src/features/booking/roomSelection.ts#L46) | Xác nhận quy tắc chung với nghiệp vụ rồi dùng cùng một nguồn kiểm tra cho ba điểm. Ca gia đình cho kết quả nhất quán. |
| P1 · Schema production | Repo có entity `assistant_conversations`, `assistant_messages`; default/dev dùng Hibernate `update`, prod dùng `validate`. Chưa thấy migration cho hai bảng. `DatabaseSchemaInitializer` chạy dưới dạng `CommandLineRunner` và chỉ nạp các script resort hiện có. Prod mới thiếu bảng có thể dừng ngay khi JPA kiểm tra schema. [application-prod.yml](../../HotelHub/src/main/resources/application-prod.yml#L17) · [DatabaseSchemaInitializer](../../HotelHub/src/main/java/com/hotelhub/common/config/DatabaseSchemaInitializer.java#L15) · [Spring Boot 3.5 Database Initialization](https://docs.spring.io/spring-boot/3.5/how-to/data-initialization.html) | Có script nâng cấp theo cách triển khai của repo. Chạy trước khi khởi động prod, kiểm tra trên DB mới và DB nâng cấp có dữ liệu. |
| P2 · Trạng thái nhiều lượt và thử lại | Lịch sử lưu văn bản, chỉ kèm tiêu chí từ phòng thực sự được trả về. Lượt hỏi lại hoặc kết quả rỗng chưa có tiêu chí đã xác nhận dạng cấu trúc. Tạo hội thoại được commit trước lời gọi Gemini; lần đầu thất bại có thể để lại hội thoại rỗng. Khi client quá hạn mà backend vẫn ghi xong, gửi lại có thể tạo một lượt khác vì request chưa có ID của lượt chat. [AssistantServiceImpl](../../HotelHub/src/main/java/com/hotelhub/assistant/service/AssistantServiceImpl.java#L48) · [ChatMemoryService](../../HotelHub/src/main/java/com/hotelhub/assistant/service/ChatMemoryService.java#L35) | Đổi ngày giữ được số khách qua nhiều lượt và qua lần tải lại hội thoại. Có quy tắc giữ/dọn lượt lỗi và kiểm thử gửi lại sau timeout. |
| P2 · Kết quả tool dễ nhập nhằng | Tối đa 6 lần gọi đặt cứng; `guard()` chạy trước `try`, nên mã `9010` có thể bị biến đổi khi lỗi đi qua vòng Spring AI. `getRoomDetails` với ID lạ trả thành công kèm `null`. ID hạng lạ có thể cho danh sách rỗng như một lần tra hợp lệ. Mỗi lần search thay kết quả của session, làm lượt so sánh nhiều bộ tiêu chí khó kiểm chứng. [ToolExecutor](../../HotelHub/src/main/java/com/hotelhub/assistant/tool/ToolExecutor.java#L38) · [RoomDetailTool](../../HotelHub/src/main/java/com/hotelhub/assistant/tool/RoomDetailTool.java#L18) · [BookingServiceImpl](../../HotelHub/src/main/java/com/hotelhub/booking/service/BookingServiceImpl.java#L1019) | Giới hạn cấu hình được, trạng thái tham số sai, không tìm thấy và lỗi truy xuất có biểu diễn rõ. Nếu hỗ trợ so sánh, giữ tiêu chí gắn với từng kết quả. |
| P2 · Draft và xác nhận lại | TTL draft áp dụng trên Redis và lúc đọc. Handoff chỉ chuyển tiêu chí qua query, checkout hiện chưa tiêu thụ `draftId`. Frontend có gửi `Idempotency-Key` khi tạo booking; đường `POST /api/v1/bookings/my` được đọc chưa cho thấy xử lý chống lặp cùng khóa. Khóa tồn kho xử lý cạnh tranh nên cần kiểm thử riêng tình huống gửi lại cùng xác nhận. [AssistantChat](../../../hotelhub-frontend/src/features/assistant/AssistantChat.tsx#L56) · [bookingApi.ts](../../../hotelhub-frontend/src/features/booking/services/bookingApi.ts#L51) · [BookingController](../../HotelHub/src/main/java/com/hotelhub/booking/controller/BookingController.java#L42) | Nếu mở API xác nhận bản nháp, kiểm quyền, TTL, tồn kho và giá ở backend. Hai lần gửi cùng khóa chỉ tạo một booking. Handoff thường tiếp tục dùng checkout hiện có. |
| P2 · Dữ liệu gửi cho model và phân trang | Chat lưu nguyên văn, lấy tiêu đề từ tin nhắn đầu, gửi lịch sử và tóm tắt phòng sang Gemini. Giới hạn số tin đã có; chưa thấy giới hạn tổng ngữ cảnh, lọc dữ liệu nhạy cảm hay thời hạn lưu cho lịch sử. `page` âm được đưa về 0, offset lớn vẫn được nhận. Việc bảo vệ owner có trong mã; smoke HTTP 401 chỉ xác nhận chặn truy cập ẩn danh. [ChatMemoryService](../../HotelHub/src/main/java/com/hotelhub/assistant/service/ChatMemoryService.java#L31) · [AssistantController](../../HotelHub/src/main/java/com/hotelhub/assistant/controller/AssistantController.java#L41) | Kiểm thử guest khác owner, giới hạn trang và lượng dữ liệu gửi. Chốt chính sách lưu/xóa và tối thiểu hóa dữ liệu gửi đi trước khi mở thêm chức năng tra cứu booking. |

## 5. Tệp dự kiến chỉnh ở các phase sau

Các đường dẫn trong nhóm Java dưới đây tính từ `HotelHub/src/main/java/com/hotelhub/assistant/`. Các mục có điều kiện chỉ áp dụng khi nghiệp vụ hoặc thử nghiệm xác nhận nhu cầu.

| Phase | Tệp hoặc nhóm tệp | Lý do |
| --- | --- | --- |
| 2 · AI Core | `config/AiProperties.java`, `config/AiConfig.java`, `client/AiClient.java`, `client/GeminiAiClient.java`, `exception/AssistantErrorCode.java`, `HotelHub/src/main/resources/application.yaml` | Cấu hình deadline, retry theo loại lỗi và giới hạn công cụ, phân loại lỗi Gemini, log metadata an toàn, kiểm thử khả năng model hiện tại. Đổi dependency khi có lỗi tương thích tái hiện hoặc tài liệu hỗ trợ rõ. |
| 2–4 · Prompt và câu trả lời | `service/AssistantOrchestrator.java`, `HotelHub/src/main/resources/prompts/hotelhub-assistant.txt`, `dto/response/ChatResponse.java` và DTO ý định nội bộ nếu cần | Chuẩn hóa dữ liệu đầu vào model, xử lý trường thiếu, ràng buộc kết quả Java với text và cards. Giữ `conversationId/message/rooms/actions` và kiểu DTO class. |
| 3 · Tool và sức chứa | `tool/ToolExecutor.java`, `tool/RoomSearchTool.java`, `tool/RoomDetailTool.java`, `dto/request/RoomSearchRequest.java` | Trả trạng thái tool rõ ràng, xác thực hạng, giữ tiêu chí khi so sánh, chuẩn hóa lọc sức chứa và phạm vi hướng nhìn. Chỉ chạm tệp Booking hoặc Property tương ứng nếu cần chia sẻ quy tắc hoặc thêm truy vấn chính xác. |
| 3 · Chính sách | `tool/HotelPolicyTool.java`, `HotelHub/src/main/resources/prompts/hotelhub-policies.txt` | Bổ sung chính sách và dịch vụ từ nguồn nội bộ đã xác nhận khi nguồn sẵn có. Tệp hiện tại đủ cho các câu hỏi cơ bản. |
| 5 · Memory | `service/AssistantServiceImpl.java`, `service/ChatMemoryService.java`, `domain/ChatConversation.java`, hai repository chat nếu cần đổi cách phân trang | Lưu tiêu chí đã xác nhận, dự liệu thất bại ở lượt đầu, thử lại và giới hạn ngữ cảnh. Người sở hữu tiếp tục lấy từ principal. |
| 5 / triển khai | SQL migration mới theo cơ chế triển khai đã chọn; cập nhật hướng dẫn triển khai | Tạo bảng, khóa ngoại và index trước khi prod chạy `validate`. Schema đang chạy và dữ liệu lịch sử cần được kiểm tra khi nâng cấp. |
| 6 · Draft và checkout | `service/BookingDraftService.java`, `tool/BookingTool.java`, `controller/AssistantController.java` và DTO draft theo phạm vi xác nhận | Giữ action `PREPARE_BOOKING_DRAFT`. Nếu phạm vi có xác nhận draft, tái sử dụng checkout và kiểm quyền, tồn kho, giá, hết hạn và lũy đẳng phía server. |
| 7 · Kiểm thử | Test mới dưới `HotelHub/src/test/java/com/hotelhub/assistant/`; `hotelhub-frontend/scripts/check-api-contracts.cjs` | Dùng Gemini giả lập trong test tự động. Bổ sung test nhiều lượt, công cụ, hai owner, rate limit, timeout, draft hết hạn và hợp đồng UI. |
| Frontend, khi cần | `hotelhub-frontend/src/features/assistant/assistant.types.ts`, `assistantApi.ts`, `AssistantChat.tsx` | Cập nhật tương thích khi có trường hỏi lại, trạng thái lỗi chi tiết hoặc loại action mới. Kịch bản cũ vẫn dùng checkout hiện có. |

Phạm vi đề xuất cho lần triển khai kế tiếp là **hỏi đủ thông tin qua nhiều lượt, nhất quán dữ liệu phòng và xử lý timeout**. Tách tra cứu booking, đa phòng và dịch vụ resort cho đến khi có yêu cầu nghiệp vụ, nguồn dữ liệu và quyền truy cập rõ ràng.

## 6. Kiểm chứng Phase 1

| Kiểm tra | Kết quả |
| --- | --- |
| Maven offline với JDK 21, chạy 10 lớp unit test có sẵn về booking, property, billing, cache và security | `BUILD SUCCESS`, **52 test đạt**, 0 lỗi và 0 bỏ qua. Ba lớp tích hợp khởi tạo application context nằm ngoài lần chạy này. |
| Maven `dependency:tree` offline | Cache thiếu `maven-dependency-plugin:3.8.1`. Các phiên bản resolve trong mục 2 được lấy từ classpath Surefire của lần chạy test thành công. |
| Frontend `npm run check:api`, `check:roles`, `check:login` | Cả ba đạt. Hợp đồng Assistant trong `check:api` dùng client mô phỏng. |
| Thăm dò chỉ đọc server cục bộ tại `127.0.0.1:8081/hotelhub` | `GET /api/v1/room-categories` trả 200 với 4 hạng; `GET /api/v1/room-types` trả 200 với 66 loại; `GET /api/v1/assistant/conversations` không có JWT trả 401. |
| Chạy thật API chat có xác thực, Gemini và checkout | Chưa chạy trong Phase 1. Không có kết luận mới về độ chính xác của model, quota, timeout upstream hoặc thanh toán đầu cuối. |

**Ca nghiệm thu ưu tiên khi triển khai.** Với đồng hồ test cố định, khách gửi ngày nhận và trả phòng ở lượt đầu. Trợ lý hỏi số khách. Lượt sau khách bổ sung “2 người lớn, không có trẻ em”. Backend tra đúng hai ngày và `adults=2`, `children=0` đúng một lần trong kịch bản đã kiểm soát. Kết quả phòng trống và lỗi tra cứu tạo hai phản hồi khác nhau. Khi mô phỏng Gemini timeout, frontend nhận được lỗi phù hợp trong ngân sách thời gian.

Phase 1 tạo báo cáo này và chạy các kiểm chứng nêu trên. Các thay đổi mã nguồn đã có trong workspace thuộc về các lượt trước.
