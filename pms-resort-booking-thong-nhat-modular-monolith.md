# Hotel Booking & PMS — Tài liệu Thống nhất Nghiệp vụ & Kiến trúc Hệ thống (HotelHub)

> [!IMPORTANT]
> **ĐỊNH DANH HỆ THỐNG: KHÁCH SẠN (HOTEL PMS), TUYỆT ĐỐI KHÔNG PHẢI RESORT**  
> Dự án là hệ thống quản lý vận hành khách sạn tiêu chuẩn (**HotelHub PMS**).  
> * **Không gian vật lý:** Tòa nhà cao tầng, quản lý theo **Tầng (`floor`)** và **Số phòng (`room_number`)** (Ví dụ: Phòng 301, 402, 505). Không sử dụng phân khu (Zone), Villa, Bungalow.  
> * **Hạng phòng:** Chuẩn khách sạn quốc tế: **Standard (STD), Superior (SUP), Deluxe (DLX), Suite (SUT)**.  
> * **Dịch vụ phòng:** **Minibar** (đồ uống/snack trong tủ lạnh phòng), **Giặt ủi (Laundry)**, **Dịch vụ ăn uống tại phòng (Room Service)**, **Phụ thu trả phòng muộn (Late Check-out) / nhận phòng sớm (Early Check-in)**.  
> * **Buồng phòng:** Phân công theo **Tầng** và **kiểm tra Minibar** khi khách làm thủ tục Check-out.

---

```text
NGHIỆP VỤ KHÁCH SẠN  →  KIẾN TRÚC TỔNG THỂ  →  KỸ THUẬT SÂU
(Actor, Quy trình        (Modular Monolith,     (Redis Lock, Concurrency,
Check-in/out, Minibar)   Bounded Contexts)      State Machine, Kafka)
```

---

# PHẦN 1 — NGHIỆP VỤ KHÁCH SẠN (HOTEL MANAGEMENT)

## 1. Hệ thống cần quản lý những đối tượng nào?

Hệ thống quản lý vận hành khách sạn (Hotel PMS — Property Management System) xoay quanh hai trục chính:

1. **Quản lý phòng ốc theo Tầng và tình trạng buồng phòng:**
   * Theo dõi các phòng vật lý theo từng **Tầng (Floor)**: Biết phòng nào đang trống sạch (`VACANT_CLEAN`), phòng nào đang có khách (`OCCUPIED`), phòng nào khách vừa trả cần dọn (`VACANT_DIRTY`), hoặc phòng đang sửa chữa (`OUT_OF_SERVICE`).
2. **Vòng đời của một lượt lưu trú (Hotel Booking & Stay):**
   * Từ lúc khách đặt phòng online theo Hạng phòng (`RoomType`), đặt cọc giữ chỗ, đến khi khách đến sảnh tiếp đón (Check-in gán số phòng cụ thể trên tầng), sử dụng Minibar/giặt ủi, trả phòng (Check-out kiểm đồ Minibar) và tất toán hóa đơn.

### Các nhóm đối tượng chính:

- **Guest (Khách hàng):** Thông tin khách lưu trú (Họ tên, CCCD/Passport, Số điện thoại, Email).
- **User / Employee (Nhân viên khách sạn):** Lễ tân, Buồng phòng theo tầng, Kế toán, Quản lý khách sạn, Admin.
- **RoomType (Hạng phòng):** Phân loại phòng theo tiêu chuẩn kinh doanh:
  * Standard (STD): Phòng tiêu chuẩn.
  * Superior (SUP): Phòng chất lượng cao, diện tích vừa.
  * Deluxe (DLX): Phòng cao cấp, view đẹp, tiện nghi cao.
  * Suite (SUT): Phòng hạng sang có phòng khách riêng biệt.
- **Room (Phòng vật lý):** Phòng cụ thể gắn liền với số phòng và số tầng (Ví dụ: Phòng `301` ở `Tầng 3`, Phòng `502` ở `Tầng 5`).
- **RatePlan (Biểu giá):** Bảng giá phòng theo ngày thường, cuối tuần, ngày lễ.
- **Booking (Đơn đặt phòng):** Ghi nhận yêu cầu đặt phòng (ngày check-in, check-out, hạng phòng, số lượng người lớn/trẻ em, số tiền cọc).
- **StayRecord / Folio (Hồ sơ lưu trú & Chi tiêu):**
  * Mở khi khách Check-in tại quầy.
  * Ghi nhận: Tiền phòng thực tế + Chi phí phát sinh (**Minibar**, **Giặt ủi**, **Room Service**, **Phụ thu trả trễ**).
- **Payment (Thanh toán):**
  * Tiền đặt cọc giữ chỗ (thanh toán khi Booking).
  * Tiền tất toán số dư khi làm thủ tục Check-out.
- **HousekeepingTask (Nhiệm vụ buồng phòng):** Phân bổ theo Tầng (`Floor`), ghi nhận trạng thái dọn dẹp và kiểm tra Minibar khi khách trả phòng.
- **Hotel KPIs & Báo cáo:** Thống kê công suất phòng (**Occupancy Rate**), giá phòng bình quân (**ADR**), doanh thu trên số phòng sẵn có (**RevPAR**).

### Người sử dụng hệ thống (Actors)

* **Guest (Khách hàng):** Tìm kiếm hạng phòng còn trống theo ngày, đặt phòng, thanh toán cọc giữ chỗ, xem lịch sử đặt phòng.
* **Receptionist (Lễ tân):**
  * Xem sơ đồ phòng trực quan theo từng Tầng.
  * Tiếp đón khách, làm thủ tục Check-in: Gán phòng trống sạch (`VACANT_CLEAN`) cụ thể cho khách.
  * Tiếp nhận khách vãng lai (Walk-in).
  * Check-out: Nhận thông báo kiểm tra Minibar từ buồng phòng, in hóa đơn tất toán và thu nốt tiền.
* **Housekeeper (Nhân viên buồng phòng):**
  * Nhận danh sách phòng cần dọn theo Tầng phụ trách.
  * Cập nhật trạng thái phòng (`VACANT_DIRTY` $\rightarrow$ `CLEANING` $\rightarrow$ `VACANT_CLEAN`).
  * Kiểm phòng khi khách check-out: Kiểm tra số lượng nước/snack minibar khách đã dùng để báo lễ tân tính tiền.
* **Accountant (Kế toán):** Đối soát doanh thu tiền phòng, doanh thu dịch vụ phụ trợ (Minibar, Giặt ủi), lịch sử giao dịch thanh toán.
* **Manager (Quản lý khách sạn):** Quản lý cấu hình hạng phòng, số phòng, giá theo mùa, theo dõi báo cáo doanh thu & tỷ lệ lấp đầy phòng.
* **Admin:** Quản trị tài khoản, phân quyền RBAC và hệ thống.

---

## 2. Vòng Đời Đặt Phòng & Vòng Đời Phòng Khách Sạn

### Vòng đời Đặt phòng (Booking Lifecycle)
```text
Khách tìm kiếm phòng trống theo ngày
   │
   ▼
Chọn Hạng phòng (STD/SUP/DLX/Suite) & Số khách
   │
   ▼
Tạo Booking (Trạng thái: PENDING - Giữ chỗ 15 phút)
   │
   ▼
Khách thanh toán tiền cọc (Deposit)
   │
   ▼
Booking chuyển sang CONFIRMED (Đã xác nhận giữ chỗ)
   │
   ▼
Khách đến sảnh khách sạn ──► Lễ tân gán số phòng cụ thể (VD: 302) ──► CHECKED_IN
   │
   ▼ (Khách ở, dùng Minibar, Giặt ủi)
   │
Khách báo trả phòng ──► Buồng phòng kiểm Minibar ──► Lễ tân in hóa đơn & thu số dư ──► CHECKED_OUT
```

*Nhánh ngoại lệ:*
* Quá 15 phút không cọc $\rightarrow$ `EXPIRED` (Tự động nhả phòng cho người khác).
* Khách yêu cầu hủy phòng theo chính sách $\rightarrow$ `CANCELLED`.
* Khách không đến nhận phòng sau giờ quy định $\rightarrow$ `NO_SHOW`.

### Vòng đời Phòng vật lý (Room Status Lifecycle)
```text
VACANT_CLEAN (Trống sạch - Sẵn sàng đón khách)
   │
   ├── Lễ tân bấm Check-in gán phòng
   ▼
OCCUPIED (Đang có khách lưu trú)
   │
   ├── Lễ tân bấm Check-out khi khách rời đi
   ▼
VACANT_DIRTY (Trống bẩn - Cần dọn dẹp & bổ sung Minibar)
   │
   ├── Buồng phòng nhận việc dọn
   ▼
CLEANING (Đang dọn dẹp)
   │
   ├── Dọn xong, kiểm tra hoàn tất
   ▼
VACANT_CLEAN (Trống sạch - Sẵn sàng cho lượt khách tiếp theo)
```
*(Trường hợp phòng bị hỏng trang thiết bị: chuyển sang `OUT_OF_SERVICE` để bảo trì).*

---

# PHẦN 2 — KIẾN TRÚC TỔNG THỂ (MODULAR MONOLITH)

## 3. Cấu trúc Module (`com.hotelhub.*`)

Hệ thống được tổ chức thành 1 ứng dụng Spring Boot duy nhất, chia rõ ranh giới theo Bounded Context:

```text
com.hotelhub
  ├── security       — Xác thực Stateless JWT, phân quyền RBAC (ADMIN, RECEPTIONIST, HOUSEKEEPER...)
  ├── guest          — Quản lý hồ sơ khách hàng (CCCD/Passport, SĐT, lịch sử lưu trú)
  ├── property       — Quản lý Hạng phòng (RoomType), Phòng theo Tầng (Room: floor, roomNumber), Bảng giá (RatePlan)
  ├── booking        — Đặt phòng trực tuyến, tính giá động theo đêm, giữ chỗ chống trùng phòng
  ├── frontoffice    — Quản lý quầy lễ tân: Sơ đồ phòng theo tầng, Check-in gán phòng, Ghi nhận Minibar/Giặt ủi, Check-out tất toán
  ├── housekeeping   — Điều phối buồng phòng theo Tầng (Floor-based Tasks), kiểm phòng Minibar
  ├── notification   — Gửi Email xác nhận đặt phòng, mã xác nhận qua Apache Kafka bất đồng bộ
  ├── report         — Báo cáo doanh thu tiền phòng, doanh thu minibar, công suất phòng (Occupancy, ADR, RevPAR)
  └── common         — Hạ tầng dùng chung: BaseEntity, ApiResponse, GlobalExceptionHandler, Redis/Kafka Configs
```

## 4. Giao Tiếp Giữa Các Module

1. **Giao tiếp đồng bộ nội bộ (Public API Interface):**
   * Các module gọi nhau qua Interface được định nghĩa trong package `publicapi` (Ví dụ: `frontoffice` gọi `propertyPublicApi.isRoomAvailable(roomId)`).
   * **Không** import trực tiếp Entity hay Repository nội bộ của module khác.
2. **Giao tiếp bất đồng bộ qua Sự kiện (Domain Events):**
   * Khi lễ tân hoàn tất Check-out $\rightarrow$ Bắn sự kiện `CheckOutCompletedEvent(roomId, floor)`.
   * Module `housekeeping` bắt sự kiện này để tự động tạo công việc dọn dẹp cho nhân viên tầng đó.
3. **Xử lý tác vụ nặng qua Kafka:**
   * Gửi email xác nhận đặt phòng, hóa đơn PDF được đẩy vào hàng đợi Kafka để không chặn luồng xử lý HTTP request của người dùng.

---

# PHẦN 3 — THIẾT KẾ CƠ SỞ DỮ LIỆU & KỸ THUẬT SÂU

## 5. Bảng Dữ Liệu Cốt Lõi (PostgreSQL)

```sql
-- 1. Quản lý phòng & tầng (Property)
room_types (
    id UUID PRIMARY KEY,
    code VARCHAR(50) UNIQUE,        -- STD, SUP, DLX, SUT
    name VARCHAR(100),              -- Standard Double, Deluxe Sea View
    base_price NUMERIC(12,2),       -- Giá niêm yết mỗi đêm
    max_occupancy INT,              -- Số người tối đa
    size_m2 DOUBLE PRECISION
);

rooms (
    id UUID PRIMARY KEY,
    room_number VARCHAR(20) UNIQUE, -- Số phòng: '101', '201', '305', '502'
    floor INT NOT NULL,             -- Tầng: 1, 2, 3, 5...
    room_type_id UUID REFERENCES room_types(id),
    status VARCHAR(30) NOT NULL     -- VACANT_CLEAN, OCCUPIED, VACANT_DIRTY, OUT_OF_SERVICE
);

-- 2. Khách hàng & Đơn đặt phòng (Booking)
guests (
    id UUID PRIMARY KEY,
    full_name VARCHAR(100),
    phone VARCHAR(20),
    email VARCHAR(100),
    id_card_number VARCHAR(50)      -- CCCD / Hộ chiếu
);

bookings (
    id UUID PRIMARY KEY,
    booking_code VARCHAR(30) UNIQUE,-- Mã đặt phòng (VD: BK-20260930-001)
    guest_id UUID NOT NULL,
    check_in_date DATE NOT NULL,
    check_out_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL,    -- PENDING, CONFIRMED, CHECKED_IN, CHECKED_OUT, CANCELLED
    total_amount NUMERIC(14,2),
    deposit_amount NUMERIC(14,2)    -- Tiền cọc đã trả
);

booking_items (
    id UUID PRIMARY KEY,
    booking_id UUID NOT NULL,
    room_type_id UUID NOT NULL,     -- Hạng phòng đã đặt trước
    room_id UUID,                   -- Phòng cụ thể được gán khi Check-in (NULL khi mới đặt)
    nightly_rate NUMERIC(14,2),
    adults INT,
    children INT
);

-- 3. Chi tiêu lưu trú & Phụ phí dịch vụ (FrontOffice / Billing)
stay_records (
    id UUID PRIMARY KEY,
    booking_id UUID NOT NULL,
    room_id UUID NOT NULL,
    actual_check_in TIMESTAMP,
    actual_check_out TIMESTAMP,
    total_room_charge NUMERIC(14,2),
    total_service_charge NUMERIC(14,2), -- Tiền Minibar + Giặt ủi...
    total_paid NUMERIC(14,2),
    balance NUMERIC(14,2),              -- Số dư còn phải thu khi Check-out
    status VARCHAR(20)                  -- ACTIVE, SETTLED
);

stay_service_charges (
    id UUID PRIMARY KEY,
    stay_record_id UUID NOT NULL,
    service_type VARCHAR(50),           -- MINIBAR, LAUNDRY, ROOM_SERVICE, LATE_CHECKOUT
    description VARCHAR(255),          -- '2 lon Redbull, 1 chai suối'
    quantity INT,
    unit_price NUMERIC(12,2),
    amount NUMERIC(12,2)
);

-- 4. Buồng phòng (Housekeeping)
housekeeping_tasks (
    id UUID PRIMARY KEY,
    room_id UUID NOT NULL,
    floor INT NOT NULL,                 -- Phân bổ theo Tầng
    housekeeper_id UUID,
    task_type VARCHAR(30),              -- CHECKOUT_CLEANING, DAILY_CLEANING, INSPECTION
    status VARCHAR(30),                 -- PENDING, IN_PROGRESS, COMPLETED
    created_at TIMESTAMP,
    completed_at TIMESTAMP
);
```

---

## 6. Điểm Nhấn Kỹ Thuật Quan Trọng

### 1. Khóa phân tán Redis chống đặt trùng phòng (Concurrency Control):
* Khi số lượng phòng trống của một hạng phòng chỉ còn 1 hoặc 2 phòng mà nhiều khách cùng bấm đặt phòng vào một thời điểm:
* Sử dụng **Redisson Distributed Lock** với chìa khóa theo hạng phòng và khoảng thời gian:
  `lock:booking:roomType:{roomTypeId}:{checkInDate}_{checkOutDate}`
* Đảm bảo chỉ 1 giao dịch được cấp phát phòng, loại bỏ hoàn toàn tình trạng bán vượt quỹ phòng (Overbooking).

### 2. Kiểm soát trạng thái chặt chẽ (State Machine):
* Chuyển đổi trạng thái đơn đặt phòng (`BookingStatus`) và trạng thái phòng thực tế (`RoomStatus`) tuân thủ nghiêm ngặt ma trận nghiệp vụ, không cho phép nhảy cóc trạng thái (Ví dụ: Không thể Check-in nếu Booking chưa `CONFIRMED` hoặc phòng chưa `VACANT_CLEAN`).
