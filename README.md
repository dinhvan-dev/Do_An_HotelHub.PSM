# HotelHub PMS — Hệ thống quản lý đặt phòng resort

HotelHub phục vụ một resort với ba loại chỗ ở: phòng trong tòa, villa nguyên căn và bungalow nguyên căn. Mỗi phòng hoặc căn có mã riêng và thuộc một phân khu. Màn hình lễ tân nhóm phòng ở Tòa chính theo tầng và hiển thị các căn tại khu riêng. Khách đặt villa hoặc bungalow bằng mã căn và kỳ lưu trú. Bộ phận buồng phòng lọc phiếu theo phân khu và cập nhật phiếu theo quyền xử lý.

---

## 📌 Tổng Quan Kiến Trúc & Công Nghệ
* **Kiến trúc:** **Modular Monolith** trên nền Spring Boot 3 & Java 21, phân chia rõ ràng theo Bounded Contexts của Domain-Driven Design (DDD).
* **Package chính:** `com.hotelhub`
* **Cơ sở dữ liệu:** PostgreSQL 16 (Dùng Hibernate DDL `update` trong môi trường Dev).
* **Khóa phân tán & Cache:** Redis 7 + Redisson (Chống đặt trùng phòng Overbooking).
* **Message Broker:** Apache Kafka chuyển sự kiện vòng đời đơn đến mô-đun thông báo để ghi nhật ký.
* **Bảo mật:** Spring Security + Stateless JWT.
* **Tài liệu API:** Swagger UI tại `http://localhost:8081/hotelhub/swagger-ui.html`.

---

## 🗂️ Danh Sách Module Nghiệp Vụ (`com.hotelhub`)
1. **`security`**: Đăng ký, đăng nhập JWT, phân quyền tài khoản (GUEST, RECEPTIONIST, HOUSEKEEPER, ACCOUNTANT, MANAGER, ADMIN).
2. **`property`**: Quản lý phân khu (`ResortZone`), hạng phòng (`RoomCategory`), loại chỗ ở (`RoomType`) và từng phòng hoặc căn (`Room`). Phòng trong tòa có tầng, còn căn ở khu riêng có thể để trống tầng.
3. **`guest`**: Hồ sơ thông tin khách lưu trú (CCCD, SĐT, Email).
4. **`booking`**: Tra cứu khả dụng theo ngày, đặt phòng theo loại hoặc đặt nguyên căn theo mã, tính giá theo đêm và giữ chỗ đơn chờ cọc VNPAY trong 5 phút. Mô-đun xử lý nhận phòng và trả phòng tại quầy.
5. **`billing`**: Quản lý bảng kê, phụ phí, thanh toán, hoàn tiền, Ví HotelHub và VNPAY.
6. **`housekeeping`**: Điều phối phiếu dọn và kiểm minibar theo phân khu, hỗ trợ lọc theo tầng tại khu dạng tòa nhà.
7. **`notification`**: Tiếp nhận sự kiện vòng đời đơn qua Kafka và ghi nhật ký.
8. **`report`**: Báo cáo doanh thu phòng & dịch vụ phụ trợ, chỉ số Occupancy Rate, ADR, RevPAR.
9. **`common`**: BaseEntity, ApiResponse chuẩn, GlobalExceptionHandler, cấu hình hạ tầng dùng chung.

---

## Tài liệu và dữ liệu mẫu

Với cấu hình mặc định hoặc profile `dev`, Hibernate tạo bảng trên database PostgreSQL đã được tạo. Backend nạp phân khu từ `db/seed-resort-zones.sql`, áp dụng `db/schema-resort.sql` và [ràng buộc phòng](HotelHub/src/main/resources/db/room-integrity.sql), rồi khởi tạo tài khoản quản trị và danh mục mặc định nếu cần. Profile `prod` yêu cầu schema đã được chuẩn bị vì Hibernate chạy ở chế độ `validate`.

Khi nâng cấp database cũ, hãy sao lưu trước. Các khóa ngoại kiểm tra cả dữ liệu lịch sử. Nếu `booking_items` hoặc `housekeeping_tasks` tham chiếu phòng bị xóa vật lý, cần khôi phục đúng ID gốc và phân khu từ bản sao lưu. Đặt `is_deleted=true`, `is_active=false` cho phòng chỉ dùng để lưu lịch sử. Kiểm tra các phòng chưa xóa có số trùng nhau khi bỏ qua hoa thường, phòng trong tòa nhà thiếu tầng và phòng bảo trì thiếu ghi chú. Nếu dữ liệu vi phạm, giao dịch khởi tạo sẽ dừng để tránh tự ý sửa lịch sử.

Khi cập nhật Booking Assistant trên `prod`, chạy [script tạo bảng bản nháp](HotelHub/src/main/resources/db/assistant-booking-drafts.sql) trên PostgreSQL trước khi khởi động bản backend mới.

- [Nạp danh mục demo resort](scripts/seed-resort-catalog.ps1)
- [Nạp tài khoản và đơn kiểm thử resort](scripts/seed-resort-workflows.sql)
- [Hướng dẫn chạy hạ tầng Docker](docker/README.md)
- [Tài liệu kiểm thử API](docs/HOTELHUB_API_TESTING_DOCUMENT.md)
- [Kiến trúc và vận hành AI Assistant](docs/assistant/02-technical.md)
- [Báo cáo kiểm thử AI Assistant](docs/assistant/07-testing.md)
- [Bộ sưu tập Postman](docs/HotelHub_API_Collection.postman_collection.json)
