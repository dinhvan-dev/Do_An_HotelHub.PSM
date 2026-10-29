# HOTELHUB PMS - TÀI LIỆU DANH SÁCH API & HƯỚNG DẪN TEST DÀNH CHO TESTER / QA

> **Phiên bản:** 1.0  
> **Hệ thống:** HotelHub Property Management System (PMS)  
> **Cập nhật ngày:** 29/10/2026  
> **Môi trường:** Local Development / Testing

---

## 1. THÔNG SỐ KẾT NỐI & CẤU HÌNH TEST

* **Base URL:** `http://localhost:8081/hotelhub`
* **Swagger UI (Giao diện web trực quan):** `http://localhost:8081/hotelhub/swagger-ui.html`
* **OpenAPI 3.0 Specs (JSON):** `http://localhost:8081/hotelhub/v3/api-docs`
* **Tài khoản Quản trị viên (Super Admin mặc định):**
  * `username`: `admin`
  * `password`: `admin123@`

### Headers bắt buộc
1. `Content-Type: application/json`
2. `Authorization: Bearer <access_token>` *(Dành cho các API yêu cầu đăng nhập)*

### Quy ước định dạng phản hồi chung (Response Format)
```json
{
  "code": 200,
  "message": "Thành công",
  "data": { ... }
}
```

---

## 2. BẢNG TRA CỨU CÁC ENUM THƯỜNG DÙNG

| Nhóm | Tên Enum | Các giá trị hợp lệ |
| :--- | :--- | :--- |
| **Phân quyền** | `Role` | `ADMIN`, `MANAGER`, `RECEPTIONIST`, `HOUSEKEEPER`, `ACCOUNTANT`, `GUEST` |
| **Trạng thái tài khoản** | `UserStatus` | `ACTIVE`, `LOCKED`, `INACTIVE` |
| **Trạng thái phòng** | `RoomStatus` | `VACANT_CLEAN`, `VACANT_DIRTY`, `OCCUPIED`, `MAINTENANCE`, `OUT_OF_SERVICE` |
| **Loại giấy tờ tùy thân**| `IdType` | `CCCD`, `PASSPORT`, `OTHER` |
| **Giới tính** | `Gender` | `MALE`, `FEMALE`, `OTHER` |
| **Nguồn đặt phòng** | `SourceType` | `DIRECT`, `ONLINE`, `OTA` |
| **Loại phụ phí** | `ChargeType` | `MINIBAR`, `LAUNDRY`, `DAMAGE`, `EXTRA_PERSON`, `EARLY_CHECKIN`, `LATE_CHECKOUT`, `OTHER` |
| **Hình thức thanh toán** | `PaymentMethod`| `CASH`, `CREDIT_CARD`, `BANK_TRANSFER`, `VNPAY` |
| **Mục đích thanh toán** | `PaymentType` | `DEPOSIT`, `FINAL_SETTLEMENT`, `REFUND` |
| **Loại việc dọn phòng** | `TaskType` | `STAYOVER_CLEAN`, `CHECKOUT_CLEAN`, `DEEP_CLEAN`, `TOUCH_UP`, `INSPECTION` |
| **Mức độ ưu tiên dọn** | `TaskPriority`| `LOW`, `NORMAL`, `HIGH`, `URGENT` |
| **Trạng thái dọn phòng**| `TaskStatus` | `PENDING`, `IN_PROGRESS`, `COMPLETED`, `CANCELLED` |

---

## 3. DANH SÁCH CHI TIẾT CÁC ENDPOINT THEO MODULE

---

### Module 1: Xác thực & Tài khoản (`Auth & User`)

#### 1.1. `POST /api/auth/login` (Public)
* **Chức năng:** Đăng nhập lấy access token & refresh token.
* **Body:**
```json
{
  "username": "admin",
  "password": "admin123@"
}
```

#### 1.2. `POST /api/auth/register` (Public)
* **Chức năng:** Đăng ký tài khoản khách hàng mới.
* **Body:**
```json
{
  "username": "guest01",
  "password": "Password123@",
  "fullName": "Nguyễn Văn Khách",
  "email": "guest01@gmail.com",
  "phoneNumber": "0987654321"
}
```

#### 1.3. `POST /api/auth/refresh-token` (Public)
* **Chức năng:** Cấp mới access token.
* **Body:**
```json
{
  "refreshToken": "<chuỗi_refresh_token>"
}
```

#### 1.4. `GET /api/users/me` (Authenticated)
* **Chức năng:** Xem thông tin cá nhân của token đang gửi.

#### 1.5. `PUT /api/users/me` (Authenticated)
* **Chức năng:** Cập nhật thông tin bản thân (họ tên, SĐT).
* **Body:**
```json
{
  "fullName": "Nguyễn Văn Admin Cập Nhật",
  "phoneNumber": "0912345678"
}
```

#### 1.6. `PUT /api/users/me/change-password` (Authenticated)
* **Chức năng:** Đổi mật khẩu tài khoản hiện tại.
* **Body:**
```json
{
  "oldPassword": "admin123@",
  "newPassword": "NewAdminPass123@"
}
```

#### 1.7. `POST /api/users/staff` (`ADMIN`, `MANAGER`)
* **Chức năng:** Tạo tài khoản nhân viên mới (Lễ tân, Buồng phòng, Kế toán,...).
* **Body:**
```json
{
  "username": "reception01",
  "password": "StaffPassword123@",
  "fullName": "Lê Lễ Tân",
  "email": "reception01@hotelhub.com",
  "phoneNumber": "0901234567",
  "role": "RECEPTIONIST"
}
```

#### 1.8. `GET /api/users/staff/all` (`ADMIN`)
* **Params:** `role` *(tùy chọn)*, `status` *(tùy chọn)*, `page=0`, `size=20`.

#### 1.9. `GET /api/users/staff?role=RECEPTIONIST` (`ADMIN`, `MANAGER`, `RECEPTIONIST`)
* **Chức năng:** Danh sách nhân viên đang hoạt động theo chức vụ.

#### 1.10. `GET /api/users/{username}` (`ADMIN`, `MANAGER`)
* **Chức năng:** Xem chi tiết tài khoản theo username.

#### 1.11. `PUT /api/users/{username}/roles` (`ADMIN`)
* **Body:**
```json
{
  "roles": ["MANAGER", "RECEPTIONIST"]
}
```

#### 1.12. `PATCH /api/users/{username}/status?status=LOCKED` (`ADMIN`, `MANAGER`)
* **Chức năng:** Khóa / mở khóa tài khoản.

#### 1.13. `DELETE /api/users/{id}` (`ADMIN`)
* **Chức năng:** Xóa mềm tài khoản.

---

### Module 2: Quản lý Loại phòng (`Room Types`)

#### 2.1. `GET /api/v1/room-types` (Public)
* **Chức năng:** Lấy danh sách các loại phòng đang mở bán.

#### 2.2. `GET /api/v1/room-types/{id}` (Public)
* **Path Variable:** `{id}` (chuỗi UUID 36 ký tự).

#### 2.3. `GET /api/v1/room-types/code/{code}` (Public)
* **Ví dụ:** `/api/v1/room-types/code/DELUXE-OCEAN`

#### 2.4. `GET /api/v1/room-types/filter` (Public)
* **Params:**
  * `adults=2` *(bắt buộc)*
  * `children=1` *(mặc định 0)*
  * `minPrice=500000` *(tùy chọn)*
  * `maxPrice=2500000` *(tùy chọn)*

#### 2.5. `GET /api/v1/room-types/admin` (`ADMIN`, `MANAGER`)
* **Chức năng:** Phân trang toàn bộ loại phòng dành cho quản trị.

#### 2.6. `POST /api/v1/room-types` (`ADMIN`, `MANAGER`)
* **Chức năng:** Thêm loại phòng mới.
* **Body:**
```json
{
  "name": "Phòng Deluxe Hướng Biển",
  "code": "DELUXE-OCEAN",
  "description": "Phòng sang trọng có ban công ngắm trọn biển",
  "basePrice": 1200000.00,
  "maxOccupancy": 2,
  "extraAdultsAllowed": 1,
  "extraChildrenAllowed": 2,
  "sizeM2": 38.5,
  "coverImageUrl": "https://images.unsplash.com/photo-1590490360182-c33d57733427",
  "active": true,
  "amenities": ["WIFI", "MINIBAR", "BATHTUB", "BALCONY", "AIR_CONDITIONER"],
  "galleryImages": []
}
```

#### 2.7. `PUT /api/v1/room-types/{id}` (`ADMIN`, `MANAGER`)
* **Chức năng:** Cập nhật thông tin loại phòng.

#### 2.8. `DELETE /api/v1/room-types/{id}` (`ADMIN`)
* **Chức năng:** Xóa mềm loại phòng.

---

### Module 3: Quản lý Phòng vật lý (`Rooms`)

#### 3.1. `GET /api/v1/rooms/summary` (Nhân viên)
* **Chức năng:** Dashboard nhanh (Tổng phòng, sạch, bẩn, đang ở, bảo trì, tỷ lệ lấp đầy).

#### 3.2. `GET /api/v1/rooms/floor-plan` (Nhân viên)
* **Params tùy chọn:** `status=VACANT_CLEAN`, `roomTypeId=...`, `floor=2`.

#### 3.3. `GET /api/v1/rooms/available?roomTypeId={roomTypeId}` (Nhân viên)
* **Chức năng:** Danh sách phòng trống sạch (`VACANT_CLEAN`) để gán phòng lúc check-in.

#### 3.4. `GET /api/v1/rooms/number/{roomNumber}` (Nhân viên)
* **Ví dụ:** `/api/v1/rooms/number/201`

#### 3.5. `GET /api/v1/rooms` (Nhân viên)
* **Params:** `status`, `floor`, `roomTypeId`, `page=0`, `size=20`.

#### 3.6. `GET /api/v1/rooms/{id}` (Nhân viên)
* **Chức năng:** Xem chi tiết phòng theo ID.

#### 3.7. `POST /api/v1/rooms` (`ADMIN`, `MANAGER`)
* **Chức năng:** Tạo phòng vật lý mới.
* **Body:**
```json
{
  "roomNumber": "201",
  "floor": 2,
  "roomTypeId": "<uuid-room-type-id>",
  "note": "Phòng cạnh thang máy",
  "active": true
}
```

#### 3.8. `PATCH /api/v1/rooms/{id}/status` (Nhân viên)
* **Chức năng:** Đổi trạng thái phòng (bẩn, sạch, sửa chữa...).
* **Body:**
```json
{
  "status": "VACANT_CLEAN",
  "note": "Đã sửa xong vòi sen và dọn dẹp"
}
```

#### 3.9. `PUT /api/v1/rooms/{id}` (`ADMIN`, `MANAGER`)
* **Chức năng:** Chỉnh sửa phòng vật lý.

#### 3.10. `DELETE /api/v1/rooms/{id}` (`ADMIN`, `MANAGER`)
* **Chức năng:** Xóa mềm phòng.

---

### Module 4: Quản lý Khách hàng (`Guests`)

#### 4.1. `POST /api/v1/guests` (`ADMIN`, `MANAGER`, `RECEPTIONIST`)
* **Chức năng:** Tạo hồ sơ khách hàng mới.
* **Body:**
```json
{
  "fullName": "Trần Văn An",
  "phoneNumber": "0912888999",
  "email": "an.tran@example.com",
  "gender": "MALE",
  "idType": "CCCD",
  "idNumber": "079090001234",
  "idIssueDate": "2020-01-15",
  "dateOfBirth": "1992-08-20",
  "nationality": "Việt Nam",
  "address": "123 Lê Lợi, Quận 1, TP.HCM",
  "preferences": "Thích phòng tầng cao, yên tĩnh"
}
```

#### 4.2. `GET /api/v1/guests` (`ADMIN`, `MANAGER`, `RECEPTIONIST`)
* **Params:** `keyword`, `idNumber`, `phoneNumber`, `page=0`, `size=20`.

#### 4.3. `GET /api/v1/guests/{id}` (`ADMIN`, `MANAGER`, `RECEPTIONIST`)
* **Chức năng:** Xem chi tiết khách hàng theo ID.

#### 4.4. `GET /api/v1/guests/lookup?idType=CCCD&idNumber=079090001234`
* **Chức năng:** Quét CCCD / Hộ chiếu tìm hồ sơ khách nhanh tại quầy lễ tân.

#### 4.5. `GET /api/v1/guests/lookup/phone?phoneNumber=0912888999`
* **Chức năng:** Tra cứu nhanh bằng số điện thoại.

#### 4.6. `GET /api/v1/guests/{id}/bookings`
* **Chức năng:** Xem toàn bộ lịch sử các lần đặt phòng trước đây của khách.

#### 4.7. `PUT /api/v1/guests/{id}`
* **Chức năng:** Cập nhật thông tin khách hàng.

#### 4.8. `PATCH /api/v1/guests/{id}/blacklist` (`ADMIN`, `MANAGER`)
* **Chức năng:** Chặn khách hàng vào Blacklist.
* **Body:**
```json
{
  "reason": "Gây rối mất trật tự và làm hỏng tài sản phòng"
}
```

#### 4.9. `DELETE /api/v1/guests/{id}/blacklist` (`ADMIN`, `MANAGER`)
* **Chức năng:** Gỡ khách hàng khỏi danh sách đen.

#### 4.10. `DELETE /api/v1/guests/{id}` (`ADMIN`, `MANAGER`)
* **Chức năng:** Xóa hồ sơ khách hàng.

---

### Module 5: Quản lý Đặt phòng (`Bookings`)

#### 5.1. `GET /api/v1/bookings/availability` (Public / Nhân viên)
* **Chức năng:** Tra cứu phòng còn trống giữa 2 khoảng thời gian.
* **Params:**
  * `checkInDate=2026-11-01`
  * `checkOutDate=2026-11-03`

#### 5.2. `GET /api/v1/bookings` (Nhân viên)
* **Params:** `keyword`, `status`, `checkInFrom`, `checkInTo`, `page=0`, `size=20`.

#### 5.3. `GET /api/v1/bookings/{id}`
* **Chức năng:** Xem chi tiết đơn đặt phòng theo UUID.

#### 5.4. `GET /api/v1/bookings/code/{bookingCode}`
* **Ví dụ:** `/api/v1/bookings/code/BK20261029001`

#### 5.5. `POST /api/v1/bookings` (`ADMIN`, `MANAGER`, `RECEPTIONIST`)
* **Chức năng:** Tạo đơn đặt phòng mới.
* **Body:**
```json
{
  "guestId": "<uuid-khach-hang>",
  "checkInDate": "2026-11-01",
  "checkOutDate": "2026-11-03",
  "sourceType": "DIRECT",
  "depositAmount": 500000.00,
  "specialRequests": "Nhận phòng sau 14h, cần giường phụ",
  "items": [
    {
      "roomTypeId": "<uuid-loai-phong>",
      "adults": 2,
      "children": 1
    }
  ]
}
```

#### 5.6. `POST /api/v1/bookings/{id}/check-in`
* **Chức năng:** Làm thủ tục nhận phòng (Gán số phòng vật lý tương ứng với từng bookingItem).
* **Body:**
```json
{
  "roomAssignments": [
    {
      "bookingItemId": "<uuid-booking-item-lay-tu-chi-tiet-booking>",
      "roomId": "<uuid-phong-vat-ly-201>"
    }
  ],
  "note": "Khách đã xuất trình CCCD gốc"
}
```

#### 5.7. `POST /api/v1/bookings/{id}/check-out`
* **Chức năng:** Làm thủ tục trả phòng (Tính toán phụ phí bồi thường nếu có).
* **Body:**
```json
{
  "damageSurcharge": 0.00,
  "note": "Khách trả phòng đúng giờ, phòng nguyên vẹn"
}
```

#### 5.8. `POST /api/v1/bookings/{id}/cancel`
* **Chức năng:** Hủy đơn đặt phòng.
* **Body:**
```json
{
  "reason": "Khách có việc đột xuất dời lịch công tác"
}
```

#### 5.9. `POST /api/v1/bookings/{id}/no-show`
* **Chức năng:** Khách không đến nhận phòng (giải phóng phòng giữ chỗ).
* **Body:**
```json
{
  "reason": "Đã quá 24h ngày nhận phòng, gọi điện không liên lạc được"
}
```

---

### Module 6: Quản lý Thu ngân & Hóa đơn (`Billing & Payments`)

#### 6.1. `POST /api/v1/billing/charges` (`ADMIN`, `MANAGER`, `RECEPTIONIST`)
* **Chức năng:** Thêm dịch vụ/phụ phí vào đơn đặt phòng.
* **Body:**
```json
{
  "bookingCode": "BK20261029001",
  "chargeType": "MINIBAR",
  "description": "2 Lon Bia Tiger + 1 Nước ngọt",
  "unitPrice": 45000.00,
  "quantity": 3
}
```

#### 6.2. `GET /api/v1/billing/bills/{bookingCode}`
* **Chức năng:** Xem hóa đơn tổng hợp (Tiền phòng + Dịch vụ phụ phí - Tiền đã cọc = Còn lại phải thu).
* **Ví dụ:** `/api/v1/billing/bills/BK20261029001`

#### 6.3. `POST /api/v1/billing/payments`
* **Chức năng:** Thu tiền mặt / Chuyển khoản (Đặt cọc hoặc Tất toán).
* **Body:**
```json
{
  "bookingCode": "BK20261029001",
  "amount": 2535000.00,
  "paymentMethod": "CASH",
  "paymentType": "FINAL_SETTLEMENT",
  "note": "Thu tiền mặt tại quầy lễ tân khi check-out"
}
```

#### 6.4. `POST /api/v1/billing/deposits` (Public / Khách)
* **Chức năng:** Nộp tiền đặt cọc.
* **Body:**
```json
{
  "bookingCode": "BK20261029001",
  "amount": 500000.00,
  "paymentMethod": "BANK_TRANSFER",
  "note": "Cọc trước 500k giữ phòng"
}
```

#### 6.5. `POST /api/v1/billing/refunds` (`ADMIN`, `MANAGER`)
* **Chức năng:** Hoàn tiền cọc khi hủy phòng hợp lệ.
* **Body:**
```json
{
  "bookingCode": "BK20261029001",
  "amount": 500000.00,
  "reason": "Hủy phòng báo trước 7 ngày theo quy định hoàn cọc"
}
```

#### 6.6. `POST /api/v1/billing/vnpay/create-payment-url`
* **Chức năng:** Sinh URL thanh toán qua cổng VNPay Sandbox.
* **Body:**
```json
{
  "bookingCode": "BK20261029001",
  "paymentType": "DEPOSIT",
  "bankCode": "NCB"
}
```
* **Lưu ý test VNPay Sandbox:** Thẻ test VNPAY:
  * Ngân hàng: `NCB`
  * Số thẻ: `9704198526191432198`
  * Tên chủ thẻ: `NGUYEN VAN A`
  * Ngày phát hành: `07/15`
  * OTP xác nhận: `123456`

---

### Module 7: Quản lý Buồng phòng (`Housekeeping`)

#### 7.1. `GET /api/v1/housekeeping/summary` (Nhân viên)
* **Chức năng:** Thống kê số lượng phòng bẩn, phòng đang dọn, phòng đã sạch.

#### 7.2. `GET /api/v1/housekeeping/tasks`
* **Params tùy chọn:** `status=PENDING`, `floor=2`.

#### 7.3. `POST /api/v1/housekeeping/tasks` (`ADMIN`, `MANAGER`, `RECEPTIONIST`)
* **Chức năng:** Tạo phiếu dọn phòng.
* **Body:**
```json
{
  "roomId": "<uuid-phong-vat-ly>",
  "taskType": "CHECKOUT_CLEAN",
  "taskPriority": "HIGH",
  "assignedStaffId": "<uuid-nhan-vien-housekeeper>",
  "notes": "Khách vừa check-out, cần dọn gấp đón khách mới lúc 14h"
}
```

#### 7.4. `PATCH /api/v1/housekeeping/tasks/{taskId}/start`
* **Chức năng:** Nhân viên buồng phòng nhận phòng và bắt đầu dọn (`PENDING` -> `IN_PROGRESS`).

#### 7.5. `PATCH /api/v1/housekeeping/tasks/{taskId}/complete`
* **Chức năng:** Hoàn tất dọn dẹp (`IN_PROGRESS` -> `COMPLETED`, phòng tự động chuyển sang `VACANT_CLEAN`).
* **Body:**
```json
{
  "notes": "Đã thay ga trải giường, bổ sung khăn tắm và vệ sinh sạch sẽ"
}
```

---

## 4. KỊCH BẢN KIỂM THỬ ĐẦU CUỐI (HAPPY PATH TEST FLOW)

```mermaid
flowchart TD
    A["1. Đăng nhập ADMIN <br> POST /api/auth/login"] --> B["2. Tạo Loại phòng <br> POST /api/v1/room-types"]
    B --> C["3. Tạo Phòng vật lý 201 <br> POST /api/v1/rooms"]
    C --> D["4. Tạo Khách hàng <br> POST /api/v1/guests"]
    D --> E["5. Tạo Đơn đặt phòng <br> POST /api/v1/bookings"]
    E --> F["6. Nhận phòng (Check-in) <br> POST /api/v1/bookings/{id}/check-in"]
    F --> G["7. Dùng dịch vụ Minibar <br> POST /api/v1/billing/charges"]
    G --> H["8. Lấy Bảng kê hóa đơn <br> GET /api/v1/billing/bills/{code}"]
    H --> I["9. Thanh toán tất toán <br> POST /api/v1/billing/payments"]
    I --> J["10. Trả phòng (Check-out) <br> POST /api/v1/bookings/{id}/check-out"]
    J --> K["11. Buồng phòng dọn dẹp <br> POST/PATCH /api/v1/housekeeping/tasks"]
    K --> L["Phòng sẵn sàng đón khách mới (VACANT_CLEAN)"]
```
