-- Dữ liệu kiểm thử cục bộ. Chạy sau seed-main-building.sql và seed-resort-catalog.ps1.
-- psql -v preview=1 chạy thử rồi hoàn tác giao dịch.
BEGIN;
SET LOCAL TIME ZONE 'Asia/Ho_Chi_Minh';
SET LOCAL lock_timeout = '6s';
LOCK TABLE users, user_roles, guests, room_types, rooms, bookings, booking_items,
    booking_charges, payments, guest_wallets, wallet_transactions, housekeeping_tasks,
    room_images, room_type_images IN EXCLUSIVE MODE;

SELECT EXISTS (
    SELECT 1 FROM users WHERE username = 'demo_rs_guest' AND created_by = 'seed-resort-workflows'
) AS demo_loaded
\gset

\if :demo_loaded
\echo Dữ liệu demo đã được nạp.
\else

CREATE TEMP TABLE demo_users ON COMMIT DROP AS
SELECT gen_random_uuid()::text AS id, spec.*
FROM (VALUES
    ('demo_rs_manager', 'Quản lý Demo', 'MANAGER', '0900000911'),
    ('demo_rs_reception', 'Lễ tân Demo', 'RECEPTIONIST', '0900000912'),
    ('demo_rs_housekeeping', 'Buồng phòng Demo', 'HOUSEKEEPER', '0900000913'),
    ('demo_rs_accountant', 'Kế toán Demo', 'ACCOUNTANT', '0900000914'),
    ('demo_rs_guest', 'Khách Resort Demo', 'GUEST', '0900000915')
) AS spec(username, full_name, role, phone_number);

INSERT INTO users (
    id, username, full_name, email, phone_number, password, status, created_at, created_by, version, is_deleted
)
SELECT id, username, full_name, username || '@example.test', phone_number,
       '$2a$10$OYwTD9bTLh2l9VFvlobV7uZiEKx6Vgn95inJbabKKJdVmKsBQNIy2',
       'ACTIVE', CURRENT_TIMESTAMP - INTERVAL '40 days', 'seed-resort-workflows', 0, FALSE
FROM demo_users;

INSERT INTO user_roles (user_id, role)
SELECT id, role FROM demo_users;

CREATE TEMP TABLE demo_guests ON COMMIT DROP AS
SELECT gen_random_uuid()::text AS id, spec.*, demo_users.id AS user_id
FROM (VALUES
    (1, 'Khách Resort Demo', '0900000915', 'ACTIVE', FALSE, 0, 'demo_rs_guest'),
    (2, 'Khách Demo Nhóm 02', '0900000916', 'ACTIVE', FALSE, 0, NULL),
    (3, 'Khách Demo Nhóm 03', '0900000917', 'ACTIVE', FALSE, 0, NULL),
    (4, 'Khách Demo VIP',     '0900000918', 'ACTIVE', TRUE,  2, NULL),
    (5, 'Khách Demo Nhóm 05', '0900000919', 'ACTIVE', FALSE, 0, NULL),
    (6, 'Khách Demo Bị Chặn', '0900000920', 'BLACKLISTED', FALSE, 0, NULL)
) AS spec(guest_no, full_name, phone_number, status, is_vip, total_stays, username)
LEFT JOIN demo_users ON demo_users.username = spec.username;

INSERT INTO guests (
    id, user_id, full_name, phone_number, email, id_type, id_number, nationality,
    status, is_vip, total_stays, blacklist_reason, created_at, created_by, version, is_deleted
)
SELECT id, user_id, full_name, phone_number,
       COALESCE(username, 'rs_guest_' || guest_no::text) || '@example.test',
       'PASSPORT', 'RSDEMO' || lpad(guest_no::text, 2, '0'), 'Việt Nam',
       status, is_vip, total_stays,
       CASE WHEN status = 'BLACKLISTED' THEN 'Hồ sơ mẫu để kiểm thử điều kiện từ chối đặt phòng.' END,
       CURRENT_TIMESTAMP - INTERVAL '40 days', 'seed-resort-workflows', 0, FALSE
FROM demo_guests;

CREATE TEMP TABLE demo_booking_spec ON COMMIT DROP AS
SELECT * FROM (VALUES
    (1,  1, '201',   0,  2, 'CONFIRMED',   'DIRECT',  'CASH',   'DEPOSIT'),
    (2,  2, '1101', -2,  0, 'CHECKED_IN',  'DIRECT',  'CASH',   'DEPOSIT'),
    (3,  3, '1102', -1,  0, 'CHECKED_IN',  'DIRECT',  'CASH',   'DEPOSIT'),
    (4,  4, '1601', -3, -1, 'CHECKED_OUT', 'DIRECT',  'CASH',   'SETTLEMENT'),
    (5,  4, '1701',-11, -9, 'CHECKED_OUT', 'DIRECT',  'VN_PAY', 'FULL_PAYMENT'),
    (6,  2, '204',   3,  5, 'CANCELLED',   'DIRECT',  'CASH',   NULL),
    (7,  3, '1001', -1,  1, 'NO_SHOW',     'DIRECT',  'CASH',   NULL),
    (8,  1, 'V-01',  2,  4, 'CONFIRMED',   'WEBSITE', 'WALLET', 'FULL_PAYMENT'),
    (9,  1, 'B-03',  3,  5, 'CONFIRMED',   'WEBSITE', 'CASH',   NULL),
    (10, 5, '1901',  5,  6, 'CONFIRMED',   'DIRECT',  'CASH',   'DEPOSIT')
) AS spec(booking_no, guest_no, room_number, arrival_offset, departure_offset, status, source_type,
          payment_method, payment_type);

CREATE TEMP TABLE demo_bookings ON COMMIT DROP AS
SELECT gen_random_uuid()::text AS id, spec.*, guest.id AS guest_id, room.id AS room_id,
       room.room_type_id, room_type.base_price AS nightly_rate,
       CURRENT_DATE + spec.arrival_offset AS check_in_date,
       CURRENT_DATE + spec.departure_offset AS check_out_date,
       spec.departure_offset - spec.arrival_offset AS nights,
       room_type.base_price * (spec.departure_offset - spec.arrival_offset) AS total_amount,
       'BK-RS-DEMO-' || lpad(spec.booking_no::text, 2, '0') AS code,
       LEAST((CURRENT_DATE + spec.arrival_offset - 2) + TIME '09:00',
             CURRENT_TIMESTAMP - INTERVAL '10 minutes') AS created_at
FROM demo_booking_spec spec
JOIN demo_guests guest USING (guest_no)
JOIN rooms room ON room.room_number = spec.room_number AND room.is_active AND NOT room.is_deleted
JOIN room_types room_type ON room_type.id = room.room_type_id AND room_type.is_active
    AND NOT room_type.is_deleted AND room_type.max_occupancy >= 2;

CREATE TEMP TABLE demo_room_states ON COMMIT DROP AS
SELECT room.id AS room_id, spec.status
FROM (VALUES ('1101','OCCUPIED'), ('1102','OCCUPIED'), ('1601','VACANT_DIRTY'), ('302','CLEANING'))
    AS spec(room_number, status)
JOIN rooms room ON room.room_number = spec.room_number AND room.is_active AND NOT room.is_deleted;

DO $$
BEGIN
    IF (SELECT count(*) FROM demo_bookings) <> 10 OR (SELECT count(*) FROM demo_room_states) <> 4 THEN
        RAISE EXCEPTION 'Thiếu phòng/căn cho bộ kiểm thử. Hãy nạp danh mục Tòa chính, Villa V-01 và Bungalow B-03.';
    END IF;

    IF EXISTS (
        SELECT 1 FROM demo_room_states state JOIN rooms room ON room.id = state.room_id
        WHERE room.status <> 'VACANT_CLEAN' OR EXISTS (
            SELECT 1 FROM housekeeping_tasks task WHERE task.room_id = room.id
              AND NOT task.is_deleted AND task.task_status IN ('PENDING', 'IN_PROGRESS')
        )
    ) OR EXISTS (
        SELECT 1 FROM demo_bookings plan JOIN rooms room ON room.id = plan.room_id
        WHERE plan.status IN ('CONFIRMED','CHECKED_IN') AND room.status = 'MAINTENANCE'
    ) OR EXISTS (
        SELECT 1 FROM demo_bookings plan
        JOIN booking_items item ON item.room_id = plan.room_id
            OR (item.room_id IS NULL AND item.room_type_id = plan.room_type_id)
        JOIN bookings current_booking ON current_booking.id = item.booking_id
        WHERE plan.status IN ('CONFIRMED','CHECKED_IN') AND NOT item.is_deleted AND NOT current_booking.is_deleted
          AND current_booking.status IN ('PENDING','CONFIRMED','CHECKED_IN')
          AND current_booking.check_in_date < plan.check_out_date
          AND current_booking.check_out_date > plan.check_in_date
    ) OR EXISTS (
        SELECT 1 FROM demo_room_states state
        JOIN booking_items item ON item.room_id = state.room_id
        JOIN bookings current_booking ON current_booking.id = item.booking_id
        WHERE NOT item.is_deleted AND NOT current_booking.is_deleted AND current_booking.status = 'CHECKED_IN'
    ) THEN
        RAISE EXCEPTION 'Một phòng demo đang được sử dụng. Không ghi đè dữ liệu vận hành.';
    END IF;
END $$;

INSERT INTO bookings (
    id, booking_code, guest_id, check_in_date, check_out_date, status, source_type,
    total_amount, deposit_amount, floor_preference, prefer_adjacent_rooms, prefer_quiet_room,
    special_requests, cancelled_at, cancel_reason, created_at, created_by, version, is_deleted
)
SELECT id, code, guest_id, check_in_date, check_out_date, status, source_type, total_amount,
       CASE WHEN payment_type = 'DEPOSIT' OR payment_method = 'WALLET'
            THEN round(total_amount * 0.30, 2) ELSE 0 END,
       'ANY', FALSE, FALSE, 'Đơn kiểm thử resort ' || code,
       CASE WHEN status = 'CANCELLED' THEN created_at + INTERVAL '2 minutes' END,
       CASE WHEN status = 'CANCELLED' THEN 'Khách demo đổi kế hoạch.' END,
       created_at, 'seed-resort-workflows', 0, FALSE
FROM demo_bookings;

INSERT INTO booking_items (
    id, booking_id, room_type_id, room_id, adults, children, nightly_rate, subtotal,
    created_at, created_by, version, is_deleted
)
SELECT gen_random_uuid()::text, id, room_type_id, room_id, 2, 0, nightly_rate, total_amount,
       created_at, 'seed-resort-workflows', 0, FALSE
FROM demo_bookings;

INSERT INTO booking_charges (
    id, booking_id, charge_type, description, quantity, unit_price, amount,
    created_at, created_by, version, is_deleted
)
SELECT gen_random_uuid()::text, id, 'ROOM_CHARGE', 'Tiền phòng/căn ' || room_number,
       nights, nightly_rate, total_amount, created_at, 'seed-resort-workflows', 0, FALSE
FROM demo_bookings
UNION ALL
SELECT gen_random_uuid()::text, id, 'MINIBAR',
       CASE booking_no WHEN 2 THEN 'Minibar - Coca-Cola' ELSE 'Minibar - Bim bim' END,
       CASE booking_no WHEN 2 THEN 2 ELSE 1 END,
       CASE booking_no WHEN 2 THEN 20000 ELSE 25000 END,
       CASE booking_no WHEN 2 THEN 40000 ELSE 25000 END,
       LEAST(check_out_date + TIME '09:00', CURRENT_TIMESTAMP),
       'seed-resort-workflows', 0, FALSE
FROM demo_bookings WHERE booking_no IN (2, 4);

INSERT INTO payments (
    id, booking_id, payment_code, payment_method, payment_status, payment_type,
    amount, note, created_at, created_by, version, is_deleted
)
SELECT gen_random_uuid()::text, id, 'PAY-' || code, payment_method, 'COMPLETED', payment_type,
       CASE payment_type
           WHEN 'DEPOSIT' THEN round(total_amount * 0.30, 2)
           WHEN 'SETTLEMENT' THEN total_amount + 25000
           ELSE total_amount
       END,
       'Giao dịch mô phỏng cho kiểm thử cục bộ.',
       CASE WHEN status = 'CHECKED_OUT' THEN check_out_date + TIME '10:00'
            ELSE created_at + INTERVAL '1 minute' END,
       'seed-resort-workflows', 0, FALSE
FROM demo_bookings WHERE payment_type IS NOT NULL;

INSERT INTO guest_wallets (id, guest_id, user_id, balance, created_at, created_by, version, is_deleted)
SELECT gen_random_uuid()::text, id, user_id, 2000000, CURRENT_TIMESTAMP - INTERVAL '1 day',
       'seed-resort-workflows', 0, FALSE
FROM demo_guests WHERE guest_no = 1;

INSERT INTO wallet_transactions (
    id, wallet_id, guest_id, user_id, transaction_code, type, status, amount,
    balance_before, balance_after, reference_code, description, created_at, created_by, version, is_deleted
)
SELECT gen_random_uuid()::text, wallet.id, wallet.guest_id, wallet.user_id,
       'WT-RS-DEMO-TOPUP', 'TOP_UP', 'COMPLETED', booking.total_amount + wallet.balance,
       0, booking.total_amount + wallet.balance, 'TOPUP-RS-DEMO',
       'Nạp số dư mô phỏng để kiểm thử ví.', CURRENT_TIMESTAMP - INTERVAL '2 hours',
       'seed-resort-workflows', 0, FALSE
FROM demo_bookings booking JOIN guest_wallets wallet ON wallet.guest_id = booking.guest_id
WHERE booking.booking_no = 8
UNION ALL
SELECT gen_random_uuid()::text, wallet.id, wallet.guest_id, wallet.user_id,
       'PAY-' || booking.code, 'BOOKING_PAYMENT', 'COMPLETED', booking.total_amount,
       booking.total_amount + wallet.balance, wallet.balance, booking.code,
       'Trả toàn bộ tiền Villa V-01 qua ví demo.', booking.created_at + INTERVAL '1 minute',
       'seed-resort-workflows', 0, FALSE
FROM demo_bookings booking JOIN guest_wallets wallet ON wallet.guest_id = booking.guest_id
WHERE booking.booking_no = 8;

INSERT INTO housekeeping_tasks (
    id, room_id, booking_id, assigned_staff_id, task_type, task_status, task_priority,
    notes, minibar_items, minibar_posted_at, start_time, completed_time, completion_notes,
    created_at, created_by, version, is_deleted
)
SELECT gen_random_uuid()::text, booking.room_id, booking.id,
       CASE WHEN spec.assign_staff THEN staff.id END, spec.task_type, spec.task_status, spec.priority,
       spec.notes, spec.minibar, CASE WHEN spec.posted THEN timing.done_at END,
       CASE WHEN spec.task_status = 'COMPLETED' THEN timing.done_at - INTERVAL '20 minutes' END,
       CASE WHEN spec.task_status = 'COMPLETED' THEN timing.done_at END,
       CASE WHEN spec.task_status = 'COMPLETED' THEN 'Đã hoàn tất trong kịch bản mẫu.' END,
       timing.done_at - INTERVAL '30 minutes', 'seed-resort-workflows', 0, FALSE
FROM (VALUES
    (2, 'MINIBAR_CHECK', 'COMPLETED', 'NORMAL', TRUE,  'Đã chốt minibar để thử trả phòng.', '{"mb-coca": 2}'::jsonb, TRUE),
    (3, 'MINIBAR_CHECK', 'PENDING',   'HIGH',   TRUE,  'Kiểm minibar trước khi trả phòng.', NULL, FALSE),
    (4, 'MINIBAR_CHECK', 'COMPLETED', 'NORMAL', TRUE,  'Minibar của đơn đã trả phòng.', '{"mb-snack": 1}'::jsonb, TRUE),
    (4, 'CHECKOUT_CLEAN', 'PENDING',  'NORMAL', FALSE, 'Dọn phòng sau khi khách trả.', NULL, FALSE),
    (5, 'MINIBAR_CHECK', 'COMPLETED', 'NORMAL', TRUE,  'Không phát sinh minibar.', '{}'::jsonb, TRUE),
    (5, 'CHECKOUT_CLEAN', 'COMPLETED','NORMAL', TRUE,  'Phòng đã dọn và sẵn sàng đón khách.', NULL, FALSE)
) AS spec(booking_no, task_type, task_status, priority, assign_staff, notes, minibar, posted)
JOIN demo_bookings booking USING (booking_no)
JOIN demo_users staff ON staff.role = 'HOUSEKEEPER'
CROSS JOIN LATERAL (VALUES (
    LEAST(booking.check_out_date + TIME '09:00' + CASE WHEN spec.task_type = 'CHECKOUT_CLEAN'
        THEN INTERVAL '1 hour 40 minutes' ELSE INTERVAL '0' END, CURRENT_TIMESTAMP)
)) AS timing(done_at);

INSERT INTO housekeeping_tasks (
    id, room_id, assigned_staff_id, task_type, task_status, task_priority,
    notes, start_time, created_at, created_by, version, is_deleted
)
SELECT gen_random_uuid()::text, room.id, staff.id, 'DEEP_CLEAN', 'IN_PROGRESS', 'NORMAL',
       'Vệ sinh định kỳ phòng 302.', CURRENT_TIMESTAMP - INTERVAL '20 minutes',
       CURRENT_TIMESTAMP - INTERVAL '30 minutes', 'seed-resort-workflows', 0, FALSE
FROM rooms room JOIN demo_users staff ON staff.role = 'HOUSEKEEPER'
WHERE room.room_number = '302' AND NOT room.is_deleted;

UPDATE rooms room
SET status = state.status, updated_at = CURRENT_TIMESTAMP,
    updated_by = 'seed-resort-workflows', version = room.version + 1
FROM demo_room_states state WHERE room.id = state.room_id;

INSERT INTO room_images (room_id, display_order, image_url)
SELECT room.id, 0, illustration.image_url
FROM (VALUES ('201', '/hospitality/room.webp'), ('V-01', '/hospitality/shore.webp'), ('B-03', '/hospitality/room.webp'))
    AS illustration(room_number, image_url)
JOIN rooms room ON room.room_number = illustration.room_number AND NOT room.is_deleted
WHERE NOT EXISTS (SELECT 1 FROM room_images image WHERE image.room_id = room.id);

INSERT INTO room_type_images (room_type_id, display_order, image_url)
SELECT DISTINCT room.room_type_id, 0, image.image_url
FROM rooms room JOIN room_images image ON image.room_id = room.id AND image.display_order = 0
WHERE NOT room.is_deleted AND room.room_number IN ('201','V-01','B-03')
  AND NOT EXISTS (SELECT 1 FROM room_type_images gallery WHERE gallery.room_type_id = room.room_type_id);

SELECT code, room_number, status, check_in_date, check_out_date
FROM demo_bookings ORDER BY booking_no;

\endif

INSERT INTO housekeeping_tasks (
    id, room_id, assigned_staff_id, task_type, task_status, task_priority,
    notes, created_at, created_by, version, is_deleted
)
SELECT gen_random_uuid()::text, room.id, staff.id, spec.task_type, 'PENDING', 'NORMAL',
       spec.note, CURRENT_TIMESTAMP, 'seed-resort-workflows', 0, FALSE
FROM (VALUES
    ('V-01', 'INSPECTION', 'Kiểm tra Villa V-01 trước ngày khách đến.'),
    ('B-03', 'DEEP_CLEAN', 'Vệ sinh Bungalow B-03 trước ngày khách đến.')
) AS spec(room_number, task_type, note)
JOIN rooms room ON room.room_number = spec.room_number AND room.is_active AND NOT room.is_deleted
JOIN users staff ON staff.username = 'demo_rs_housekeeping' AND staff.created_by = 'seed-resort-workflows'
    AND staff.status = 'ACTIVE' AND NOT staff.is_deleted
WHERE room.status = 'VACANT_CLEAN'
  AND NOT EXISTS (
      SELECT 1 FROM housekeeping_tasks task WHERE task.room_id = room.id
        AND ((task.created_by = 'seed-resort-workflows' AND task.task_type = spec.task_type)
             OR (NOT task.is_deleted AND task.task_status IN ('PENDING','IN_PROGRESS')))
  );

\if :{?preview}
ROLLBACK;
\else
COMMIT;
\endif
