-- Chạy trước khi khởi động với ddl-auto=validate. Đơn cũ dùng lịch đặt nếu thiếu ngày thực tế.
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS actual_check_in_date date;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS actual_check_out_date date;
