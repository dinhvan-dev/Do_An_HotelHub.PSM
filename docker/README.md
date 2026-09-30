# Hướng dẫn khởi chạy hạ tầng dự án PMS (HotelHub)

Thư mục này chứa toàn bộ cấu hình container phục vụ cho việc phát triển và vận hành hệ thống PMS.

## 1. Danh sách dịch vụ hạ tầng

| Dịch vụ | Cổng (Port) | Tài khoản / Mật khẩu | Mục đích sử dụng trong PMS |
|---|---|---|---|
| **PostgreSQL 16** | `5432` | `postgres` / `password123` (DB: `hotelhub`) | Cơ sở dữ liệu chính (bảng xương sống `Room`, `Booking`, `Invoice`, `Payment`, v.v.) |
| **Redis 7** | `6379` | Mật khẩu: `redis123` | **Redisson Distributed Lock** chống đặt trùng phòng cuối & Cache phòng trống |
| **Apache Kafka** | `9092` | Không | Xử lý tác vụ bất đồng bộ (Gửi Email xác nhận, Hóa đơn, đồng bộ kênh OTA) |
| **Zookeeper** | `2181` | Không | Quản lý cụm Kafka broker |
| **Prometheus** | `9090` | Không | Thu thập chỉ số hiệu năng (Metrics) từ Spring Actuator |
| **Grafana** | `3000` | `admin` / `admin` | Dashboard trực quan hóa hiệu năng & vận hành thời gian thực |

## 2. Lệnh vận hành

- **Khởi động tất cả dịch vụ chạy nền:**
  ```bash
  docker compose up -d
  ```

- **Kiểm tra trạng thái các container:**
  ```bash
  docker compose ps
  ```

- **Xem log hệ thống:**
  ```bash
  docker compose logs -f
  ```

- **Dừng và xóa container (vẫn giữ dữ liệu trong volume):**
  ```bash
  docker compose down
  ```

- **Dừng và xóa toàn bộ dữ liệu làm sạch môi trường:**
  ```bash
  docker compose down -v
  ```
