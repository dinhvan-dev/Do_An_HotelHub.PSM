# 🏨 HotelHub PMS — Hệ Thống Quản Lý Khách Sạn (Hotel Management System)

> [!IMPORTANT]
> **ĐỊNH DANH HỆ THỐNG: ĐÂY LÀ HỆ THỐNG QUẢN LÝ KHÁCH SẠN (HOTEL PMS), KHÔNG PHẢI KHU NGHỈ DƯỠNG (RESORT).**
> - **Mô hình không gian:** Tòa nhà khách sạn nhiều tầng, quản lý phòng vật lý theo **Tầng (`floor`)** và **Số phòng (`room_number`)** (Ví dụ: 101, 202, 305, 501).
> - **Hạng phòng:** **Standard (STD), Superior (SUP), Deluxe (DLX), Suite (SUT)**.
> - **Dịch vụ gia tăng nội khu:** **Minibar** (tủ lạnh phòng), **Giặt ủi (Laundry)**, **Room Service**, **Phụ thu trả phòng muộn (Late Check-out) / nhận phòng sớm (Early Check-in)**.
> - **Buồng phòng:** Phân công theo **Tầng** và **kiểm tra đồ Minibar** khi khách làm thủ tục Check-out tại sảnh lễ tân.

---

## 📌 Tổng Quan Kiến Trúc & Công Nghệ
* **Kiến trúc:** **Modular Monolith** trên nền Spring Boot 3 & Java 21, phân chia rõ ràng theo Bounded Contexts của Domain-Driven Design (DDD).
* **Package chính:** `com.hotelhub`
* **Cơ sở dữ liệu:** PostgreSQL 16 (Dùng Hibernate DDL `update` trong môi trường Dev).
* **Khóa phân tán & Cache:** Redis 7 + Redisson (Chống đặt trùng phòng Overbooking).
* **Message Broker:** Apache Kafka (Gửi email xác nhận đặt phòng, mã QR Check-in bất đồng bộ).
* **Bảo mật:** Spring Security + Stateless JWT.
* **Tài liệu API:** Swagger UI tại `http://localhost:8080/hotelhub/swagger-ui.html`.

---

## 🗂️ Danh Sách Module Nghiệp Vụ (`com.hotelhub`)
1. **`security`**: Đăng ký, đăng nhập JWT, phân quyền tài khoản (GUEST, RECEPTIONIST, HOUSEKEEPER, ACCOUNTANT, MANAGER, ADMIN).
2. **`property`**: Quản lý Hạng phòng (`RoomType`), Phòng vật lý theo Tầng (`Room`: `floor`, `roomNumber`, `status`), Trạng thái phòng (`VACANT_CLEAN`, `OCCUPIED`, `VACANT_DIRTY`, `OUT_OF_SERVICE`).
3. **`guest`**: Hồ sơ thông tin khách lưu trú (CCCD, SĐT, Email).
4. **`booking`**: Khách đặt theo Hạng phòng, giữ chỗ 15 phút, tính giá động theo đêm, thanh toán cọc giữ chỗ.
5. **`frontoffice`**: Sơ đồ phòng theo tầng, Check-in gán phòng cụ thể, ghi nhận phụ phí Minibar/Giặt ủi, Check-out tất toán hóa đơn.
6. **`housekeeping`**: Điều phối dọn phòng theo Tầng, kiểm tra Minibar khi khách trả phòng.
7. **`notification`**: Gửi email xác nhận, mã QR Check-in qua Kafka.
8. **`report`**: Báo cáo doanh thu phòng & dịch vụ phụ trợ, chỉ số Occupancy Rate, ADR, RevPAR.
9. **`common`**: BaseEntity, ApiResponse chuẩn, GlobalExceptionHandler, cấu hình hạ tầng dùng chung.

---

## 📖 Tài Liệu Tham Khảo Chi Tiết
* [Tài liệu Nghiệp vụ & Kiến trúc Thống nhất](pms-resort-booking-thong-nhat-modular-monolith.md)
* [Tài liệu Chi tiết Luồng Vận hành & Kỹ thuật Chuyên sâu](RESORT-TONG-QUAN-VA-NGHIEP-VU-modified.md)
* [Hướng dẫn Khởi chạy Hạ tầng Docker](docker/README.md)
