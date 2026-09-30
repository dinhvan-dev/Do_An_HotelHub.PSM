# 🏨 HOTELHUB PMS — TÀI LIỆU TỔNG QUAN KIẾN TRÚC & NGHIỆP VỤ HỆ THỐNG KHÁCH SẠN

> [!IMPORTANT]
> **ĐỊNH DANH HỆ THỐNG: KHÁCH SẠN (HOTEL MANAGEMENT SYSTEM - HOTEL PMS), KHÔNG PHẢI RESORT**  
> **Dự án**: Hệ thống Quản lý Vận hành Khách sạn & Đặt phòng Trực tuyến (Hotel Management & Property Management System)  
> **Tên hệ thống**: **HotelHub PMS**  
> **Kiến trúc**: **Modular Monolith** (Clean Architecture / DDD Bounded Contexts trên nền Java 21 & Spring Boot 3)  
> **Package Base**: `com.hotelhub`  
> **Cấu trúc không gian vật lý**: Tòa nhà khách sạn nhiều tầng, quản lý phòng theo **Tầng (`floor`)** và **Số phòng (`room_number`)** (VD: Phòng 101, 205, 302, 501).

---

## 📑 MỤC LỤC

1. [Bức tranh tổng thể & Hai trục vận hành cốt lõi của Khách sạn](#1-bức-tranh-tổng-thể--hai-trục-vận-hành-cốt-lõi-của-khách-sạn)
2. [Sơ đồ kiến trúc hệ thống (System Architecture)](#2-sơ-đồ-kiến-trúc-hệ-thống-system-architecture)
   - [2.1. Cấu trúc Package chi tiết của Source Code](#21-cấu-trúc-package-chi-tiết-của-source-code)
3. [Bản đồ Module & Chi tiết nghiệp vụ từng phần](#3-bản-đồ-module--chi-tiết-nghiệp-vụ-từng-phần)
   - [3.1. Common (Hạ tầng & Dùng chung)](#31-common-hạ-tầng--dùng-chung)
   - [3.2. Security Module (Xác thực & RBAC)](#32-security-module-xác-thực--rbac)
   - [3.3. Property Module (Tầng, Hạng phòng, Phòng vật lý & Tiện nghi)](#33-property-module-tầng-hạng-phòng-phòng-vật-lý--tiện-nghi)
   - [3.4. Booking Module (Đặt phòng theo hạng phòng, Giữ chỗ & Cọc)](#34-booking-module-đặt-phòng-theo-hạng-phòng-giữ-chỗ--cọc)
   - [3.5. Front Office Module (Lễ tân, Check-in gán phòng trên tầng, Dịch vụ Minibar/Giặt ủi, Check-out)](#35-front-office-module-lễ-tân-check-in-gán-phòng-trên-tầng-dịch-vụ-minibargiặt-ủi-check-out)
   - [3.6. Housekeeping Module (Buồng phòng theo Tầng & Kiểm Minibar)](#36-housekeeping-module-buồng-phòng-theo-tầng--kiểm-minibar)
   - [3.7. Notification Module (Async Kafka & Email xác nhận)](#37-notification-module-async-kafka--email-xác-nhận)
   - [3.8. Report Module (Báo cáo doanh thu phòng & dịch vụ, Chỉ số Occupancy, ADR, RevPAR)](#38-report-module-báo-cáo-doanh-thu-phòng--dịch-vụ-chỉ-số-occupancy-adr-revpar)
4. [Các luồng nghiệp vụ liên Module (End-to-End Flows)](#4-các-luồng-nghiệp-vụ-liên-module-end-to-end-flows)
   - [4.1. Luồng Khách đặt phòng Online & Đặt cọc](#41-luồng-khách-đặt-phòng-online--đặt-cọc)
   - [4.2. Luồng Vận hành Check-in / Tiêu thụ Minibar / Check-out tất toán](#42-luồng-vận-hành-check-in--tiêu-thụ-minibar--check-out-tất-toán)
5. [Thiết kế Kỹ thuật chuyên sâu](#5-thiết-kế-kỹ-thuật-chuyên-sâu)
   - [5.1. Xử lý đồng thời khi đặt phòng (Redis Distributed Lock)](#51-xử-lý-đồng-thời-khi-đặt-phòng-redis-distributed-lock)
   - [5.2. Máy trạng thái (State Machine)](#52-máy-trạng-thái-state-machine)
6. [Ma trận Công nghệ & Cấu hình Hạ tầng](#6-ma-trận-công-nghệ--cấu-hình-hạ-tầng)

---

# 1. BỨC TRANH TỔNG THỂ & HAI TRỤC VẬN HÀNH CỐT LÕI CỦA KHÁCH SẠN

Hệ thống **HotelHub PMS** là giải pháp quản lý khách sạn toàn diện, giải quyết triệt để 2 bài toán sống còn:

```mermaid
graph LR
    subgraph Trục 1: Quản lý Quỹ Phòng Khách Sạn Theo Tầng
        INV["Quỹ Phòng Vật Lý (Rooms)<br/>Quản lý theo Tầng (Floor 1, 2, 3...)<br/>Theo Hạng phòng (STD, SUP, DLX, Suite)<br/>Biết chính xác phòng Trống Sạch, Có Khách, hay Cần Dọn"]
    end

    subgraph Trục 2: Vòng Đời Lượt Lưu Trú (Guest Stay Lifecycle)
        BK["Booking (Khách đặt theo Hạng phòng & Đặt cọc)"] --> FO["FrontOffice (Lễ tân Check-in, Chọn phòng theo Tầng)"]
        FO --> FOL["Dịch vụ Khách sạn (Minibar, Giặt ủi, Room Service)"]
        FOL --> CO["Check-out (Buồng phòng kiểm Minibar, Lễ tân thu nốt tiền)"]
        CO --> HK["Housekeeping (Dọn dẹp theo Tầng)"]
        HK --> AV["Phòng Sạch (VACANT_CLEAN) Sẵn sàng cho khách tiếp theo"]
    end
```

---

# 2. SƠ ĐỒ KIẾN TRÚC HỆ THỐNG (SYSTEM ARCHITECTURE)

```mermaid
graph TD
    Client["Client Layer<br/>(React SPA: Web Đặt phòng cho Khách / Màn hình Lễ tân & Buồng phòng)"] -->|REST API / Bearer JWT| Monolith

    subgraph Monolith ["Spring Boot 3 Application (Modular Monolith — com.hotelhub)"]
        Security["🔐 security<br/>Auth, RBAC, JWT"]
        Property["🏢 property<br/>Floor, Room, RoomType, RatePlan"]
        Booking["📅 booking<br/>Reservation, Dynamic Pricing, Deposit"]
        FrontOffice["🛎️ frontoffice<br/>CheckIn, CheckOut, Assign Room, Minibar/Laundry"]
        Housekeeping["🧹 housekeeping<br/>Floor Tasks, Minibar Inspection"]
        Report["📊 report<br/>Occupancy, RevPAR, ADR, Revenue"]
        Notification["🔔 notification<br/>Email, QR Code Check-in"]
        Common["🌐 common: BaseEntity, ApiResponse, Exceptions, Configs"]
        EventBus["⚡ In-Process Event Bus (Spring Domain Events)"]
    end

    Booking -.->|Method Call| Property
    FrontOffice -.->|Method Call| Property
    FrontOffice -.->|Method Call| Booking

    Booking ==>|BookingConfirmedEvent| EventBus
    FrontOffice ==>|CheckOutCompletedEvent| EventBus
    EventBus ==> Housekeeping
    EventBus ==> Notification

    Booking ==>|Commit ACID| DB[("🐘 PostgreSQL")]
    EventBus ==>|Out-of-process Event| Kafka["📨 Apache Kafka"]
    Kafka ==> Notification
```

## 2.1. Cấu Trúc Package Chi Tiết Của Source Code

```text
src/main/java/com/hotelhub/
│
├── HotelHubApplication.java
│
├── common/
│   ├── config/        — Cấu hình Redis, Kafka, Swagger, Jackson...
│   ├── domain/        — BaseEntity, AuditableEntity dùng chung cho toàn bộ Entity
│   ├── event/         — Định nghĩa Domain Event (Spring Modulith / Event Bus)
│   ├── exception/     — Xử lý ngoại lệ tập trung (GlobalExceptionHandler, BusinessException)
│   ├── response/      — Chuẩn hóa API Response (ApiResponse, PageResponse)
│   └── util/          — Hàm tiện ích (DateUtil, SecurityUtils...)
│
├── security/
│   ├── config/        — Spring SecurityFilterChain, CORS, PasswordEncoder
│   ├── controller/    — REST API xác thực: Login, Register, Refresh Token
│   ├── domain/        — User, Role, CustomUserDetails
│   ├── dto/           — Request/Response DTO cho đăng nhập, phân quyền
│   ├── jwt/           — JwtTokenProvider, JwtFilter
│   ├── repository/    — UserRepository, RoleRepository
│   └── service/       — AuthService, UserService
│
├── property/
│   ├── publicapi/     — Interface công khai (kiểm tra phòng trống, lấy giá, thông tin phòng)
│   ├── controller/    — REST API: Quản lý Phòng theo Tầng (Room), Hạng phòng (RoomType), Bảng giá (RatePlan)
│   ├── domain/        — Room (floor, roomNumber, status), RoomType (code, basePrice, maxOccupancy), RoomStatus
│   ├── dto/           — Request/Response DTO cho Room và RoomType
│   ├── mapper/        — RoomMapper, RoomTypeMapper (MapStruct)
│   ├── repository/    — RoomRepository, RoomTypeRepository
│   └── service/       — RoomService, RoomTypeService
│
├── booking/
│   ├── publicapi/     — Interface công khai cung cấp thông tin Booking cho FrontOffice, Report
│   ├── controller/    — REST API đặt phòng: Tìm phòng trống, Tạo booking, Đặt cọc, Hủy phòng
│   ├── domain/        — Booking, BookingItem, BookingStatus, SourceType
│   ├── dto/           — BookingRequest, BookingResponse, AvailabilityCheckDto
│   ├── event/         — BookingConfirmedEvent, BookingCancelledEvent
│   ├── mapper/        — BookingMapper
│   ├── repository/    — BookingRepository, BookingItemRepository
│   └── service/       — BookingService (Khóa phân tán Redis chống đặt trùng, tính tiền theo đêm)
│
├── frontoffice/
│   ├── publicapi/     — Interface cho các module khác
│   ├── controller/    — REST API lễ tân: Sơ đồ phòng theo tầng, Check-in gán phòng, Thêm phí Minibar/Giặt ủi, Check-out
│   ├── domain/        — StayRecord, StayServiceCharge, SettlementPayment
│   ├── dto/           — CheckInRequest, CheckOutRequest, AddChargeRequest
│   ├── repository/    — StayRecordRepository, StayServiceChargeRepository
│   └── service/       — FrontOfficeService (Check-in, Check-out, tính số dư tất toán)
│
├── housekeeping/
│   ├── controller/    — REST API buồng phòng: Danh sách phòng cần dọn theo Tầng, Cập nhật dọn xong
│   ├── domain/        — HousekeepingTask (room_id, floor, task_type, status)
│   ├── listener/      — Lắng nghe sự kiện CheckOutCompletedEvent để tự động tạo Task dọn phòng theo Tầng
│   ├── repository/    — HousekeepingTaskRepository
│   └── service/       — HousekeepingService (Phân công dọn theo Tầng, kiểm Minibar)
│
├── notification/
│   ├── consumer/      — Kafka Consumer nhận event gửi email
│   ├── dto/           — EmailNotificationDto
│   └── service/       — EmailService (Gửi email xác nhận đặt phòng, mã QR Check-in)
│
└── report/
    ├── controller/    — REST API báo cáo: Báo cáo doanh thu tiền phòng, Minibar, Công suất phòng (Occupancy, ADR, RevPAR)
    ├── dto/           — HotelKpiReportDto, RevenueReportDto
    └── service/       — ReportService (Tính toán các chỉ số kinh doanh khách sạn)
```

---

# 3. BẢN ĐỒ MODULE & CHI TIẾT NGHIỆP VỤ KHÁCH SẠN

## 3.1. `security` (Xác thực & Phân quyền RBAC)
* Phân chia vai trò nhân viên khách sạn rõ ràng:
  * `GUEST`: Khách đặt phòng trực tuyến, theo dõi đơn đặt của chính mình.
  * `RECEPTIONIST`: Lễ tân quầy tiếp đón, xem sơ đồ phòng theo tầng, check-in gán phòng, ghi nhận minibar, check-out thu tiền.
  * `HOUSEKEEPER`: Nhân viên buồng phòng dọn dẹp theo tầng, báo cáo kiểm đồ minibar.
  * `ACCOUNTANT`: Kế toán kiểm soát doanh thu tiền phòng và dịch vụ phụ trợ.
  * `MANAGER` / `ADMIN`: Quản trị hệ thống, quản lý danh mục phòng, tầng, giá phòng, xem báo cáo tổng thể.

## 3.2. `property` (Quản lý Phòng theo Tầng & Hạng phòng)
* Quản lý thực tế không gian khách sạn:
  * **Hạng phòng (`RoomType`):** Standard (STD), Superior (SUP), Deluxe (DLX), Suite (SUT). Mỗi hạng có diện tích (`sizeM2`), số người tối đa (`maxOccupancy`), giá cơ bản (`basePrice`).
  * **Phòng vật lý (`Room`):** Mỗi phòng thuộc về một Hạng phòng, có số phòng (`roomNumber`: VD "301") và tầng (`floor`: 3).
  * **Trạng thái phòng (`RoomStatus`):** `VACANT_CLEAN` (Trống sạch), `OCCUPIED` (Có khách), `VACANT_DIRTY` (Trống bẩn sau check-out), `OUT_OF_SERVICE` (Bảo trì).

## 3.3. `booking` (Đặt phòng & Giữ chỗ chống trùng)
* Tiếp nhận yêu cầu đặt phòng trực tuyến:
  * Khách chỉ định: Ngày Check-in, Ngày Check-out, Hạng phòng, Số người.
  * Áp dụng **Redis Distributed Lock (Redisson)** để đảm bảo tại cùng một tích tắc, không bao giờ bán vượt quá số lượng phòng còn trống của hạng phòng đó.
  * Giữ chỗ tạm thời 15 phút với trạng thái `PENDING`. Sau khi khách thanh toán cọc $\rightarrow$ chuyển sang `CONFIRMED`.

## 3.4. `frontoffice` (Lễ tân, Check-in, Dịch vụ Minibar & Check-out)
* **Check-in:** Khi khách đến quầy, lễ tân mở sơ đồ phòng của Tầng tương ứng, chọn 1 phòng cụ thể đang ở trạng thái `VACANT_CLEAN` để gán vào đơn đặt phòng của khách. Phòng đổi sang `OCCUPIED`. Mở hồ sơ `StayRecord`.
* **Ghi nhận dịch vụ trong thời gian lưu trú:** Khách uống nước trong tủ lạnh Minibar, gửi đồ giặt ủi hoặc gọi đồ ăn Room Service $\rightarrow$ Lễ tân ghi nhận phụ phí vào `StayServiceCharge`.
* **Check-out:** Nhận kết quả kiểm tra Minibar từ buồng phòng, tính tổng số dư cần thu:
  $$\text{Số dư} = \text{Tiền phòng} + \text{Phụ phí Minibar/Giặt ủi} - \text{Tiền cọc đã trả}$$
  Khách thanh toán nốt $\rightarrow$ Phòng đổi sang `VACANT_DIRTY`, đóng hồ sơ lưu trú.

## 3.5. `housekeeping` (Buồng phòng theo Tầng & Kiểm Minibar)
* Phân công công việc dọn dẹp theo **Tầng (Floor)** giúp nhân viên buồng phòng không phải di chuyển lộn xộn giữa các tầng.
* Khi khách làm thủ tục Check-out, lễ tân yêu cầu buồng phòng kiểm tra Minibar phòng đó xem khách đã dùng những đồ uống/snack gì để tính tiền.
* Sau khi dọn xong và bổ sung đầy đủ đồ Minibar mới, nhân viên cập nhật phòng về lại trạng thái `VACANT_CLEAN`.

## 3.6. `report` (Chỉ số Kinh doanh Khách sạn)
* **Occupancy Rate (%)**: Tỷ lệ phòng có khách / Tổng số phòng của khách sạn.
* **ADR (Average Daily Rate)**: Giá bán bình quân 1 phòng/đêm.
* **RevPAR (Revenue Per Available Room)**: Doanh thu phòng trên tổng số phòng sẵn có.

---

# 4. CÁC LUỒNG NGHIỆP VỤ LIÊN MODULE (END-TO-END FLOWS)

## 4.1. Luồng Khách đặt phòng Online & Đặt cọc

```mermaid
sequenceDiagram
    autonumber
    actor Guest as Khách đặt phòng
    participant Client as Web Khách sạn (React)
    participant BK as booking module
    participant PROP as property module
    participant REDIS as Redis Lock
    participant KAF as Apache Kafka
    participant NOT as notification module

    Guest->>Client: Chọn ngày Check-in/out, Hạng phòng (VD: Deluxe)
    Client->>BK: POST /api/v1/bookings
    BK->>REDIS: Acquire Lock: lock:booking:roomType:{id}:{dates}
    BK->>PROP: Kiểm tra số lượng phòng Deluxe còn trống trong khoảng ngày
    PROP-->>BK: Xác nhận còn phòng khả dụng
    BK->>BK: Tạo Booking (PENDING - Giữ chỗ 15 phút)
    BK->>REDIS: Release Lock
    BK-->>Client: Trả về mã đặt phòng & thông tin thanh toán cọc
    Guest->>Client: Thanh toán tiền cọc
    Client->>BK: Xác nhận thanh toán cọc thành công
    BK->>BK: Đổi trạng thái Booking -> CONFIRMED
    BK->>KAF: Publish Event BOOKING_CONFIRMED
    KAF->>NOT: Consume message
    NOT->>Guest: Gửi Email xác nhận kèm mã QR nhận phòng
```

## 4.2. Luồng Vận hành Check-in / Tiêu thụ Minibar / Check-out tất toán

```mermaid
sequenceDiagram
    autonumber
    actor Rec as Lễ tân Khách sạn
    actor HK as Buồng phòng theo Tầng
    participant FO as frontoffice module
    participant PROP as property module
    participant HKM as housekeeping module

    Note over Rec, FO: ĐÓN TIẾP & CHECK-IN
    Rec->>FO: Tra cứu mã Booking / Quét mã QR của khách
    FO->>PROP: Lấy danh sách phòng Deluxe đang VACANT_CLEAN
    Rec->>FO: Chọn gán phòng cụ thể (VD: Phòng 302 - Tầng 3)
    FO->>PROP: Đổi trạng thái Phòng 302 -> OCCUPIED
    FO->>FO: Đổi Booking -> CHECKED_IN, Mở StayRecord

    Note over Rec, FO: TRONG KỲ NGHỈ (TIÊU DÙNG MINIBAR / GIẶT ỦI)
    Rec->>FO: Ghi nhận phụ phí (2 lon Coca, 1 áo sơ mi giặt ủi) vào StayRecord

    Note over Rec, HK: TRẢ PHÒNG & TẤT TOÁN
    Rec->>HK: Báo kiểm phòng 302 khi khách xuống quầy
    HK-->>Rec: Xác nhận khách dùng thêm 1 gói snack Minibar
    Rec->>FO: Cập nhật phí snack vào hóa đơn
    FO->>FO: Tính tổng số dư = Tiền phòng + Phí Minibar - Tiền cọc trước
    Rec->>FO: Thu nốt số dư từ khách & Hoàn tất Check-out (Booking -> CHECKED_OUT)
    FO->>PROP: Đổi trạng thái Phòng 302 -> VACANT_DIRTY
    FO->>HKM: Bắn sự kiện CheckOutCompletedEvent(Phòng 302, Tầng 3)

    Note over HKM, PROP: DỌN DẸP BUỒNG PHÒNG THEO TẦNG
    HKM->>HKM: Tự động giao việc dọn dẹp Tầng 3
    HK->>HKM: Dọn phòng, thay drap, bổ sung đồ Minibar mới -> Hoàn tất
    HKM->>PROP: Đổi trạng thái Phòng 302 -> VACANT_CLEAN (Sẵn sàng cho khách mới)
```

---

# 5. THIẾT KẾ KỸ THUẬT CHUYÊN SÂU

## 5.1. Xử lý đồng thời khi đặt phòng (Redis Distributed Lock)
Tránh bán vượt quá số phòng sẵn có khi nhiều khách hàng cùng bấm đặt phòng vào mùa du lịch:
1. **Lớp 1 (Redis Lock)**: Sử dụng Redisson khóa tạm thời theo `lock:booking:roomType:{id}:{dates}` trong mili-giây xử lý giao dịch.
2. **Lớp 2 (Database Optimistic Locking)**: Sử dụng trường `@Version` trên PostgreSQL để tránh mất mát dữ liệu khi có nhiều luồng cập nhật đồng thời.

## 5.2. Máy trạng thái (State Machine)

### 1. Vòng đời đơn đặt phòng (`BookingStatus`)
$$
\text{PENDING} \xrightarrow{\text{Thanh toán cọc}} \text{CONFIRMED} \xrightarrow{\text{Check-in gán phòng}} \text{CHECKED\_IN} \xrightarrow{\text{Tất toán Check-out}} \text{CHECKED\_OUT}
$$
*Nhánh ngoại lệ*: `PENDING` $\rightarrow$ `EXPIRED` (quá 15 phút không cọc); `CONFIRMED` $\rightarrow$ `CANCELLED` hoặc `NO_SHOW`.

### 2. Vòng đời phòng vật lý (`RoomStatus`)
$$
\text{VACANT\_CLEAN} \xrightarrow{\text{Check-in}} \text{OCCUPIED} \xrightarrow{\text{Check-out}} \text{VACANT\_DIRTY} \xrightarrow{\text{Dọn dẹp}} \text{CLEANING} \xrightarrow{\text{Hoàn tất}} \text{VACANT\_CLEAN}
$$

---

# 6. MA TRẬN CÔNG NGHỆ & CẤU HÌNH HẠ TẦNG

| Thành phần | Công nghệ / Thư viện | Ghi chú & Mục đích sử dụng |
|---|---|---|
| **Core Framework** | Java 21, Spring Boot 3.3.2 | Nền tảng cốt lõi của ứng dụng backend |
| **Kiến trúc** | Modular Monolith | Phân tách module độc lập theo Bounded Context |
| **Cơ sở dữ liệu** | PostgreSQL 16 | 1 Database duy nhất, hỗ trợ ACID Transaction |
| **Quản lý DB Schema** | Hibernate Auto-DDL (`ddl-auto: update`) | Tự động cập nhật bảng từ `@Entity` trong môi trường Dev |
| **Distributed Lock & Cache** | Redis 7, Redisson 3.34.1 | Khóa phân tán chống overbooking & Caching phòng trống |
| **Message Broker (Async)** | Apache Kafka | Gửi email xác nhận đặt phòng, mã QR Check-in |
| **Xác thực & Phân quyền** | Spring Security 6, JJWT, BCrypt | Xác thực Stateless JWT, phân quyền RBAC đa vai trò |
| **Tài liệu API** | Springdoc OpenAPI (Swagger UI) | Tự động sinh tài liệu API tại `/hotelhub/swagger-ui.html` |
| **Môi trường & Container** | Docker Compose | Chạy Postgres, Redis, Kafka, Prometheus, Grafana |
