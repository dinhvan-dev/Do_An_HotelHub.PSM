-- Chạy sau khi backend khởi tạo danh mục mặc định. Dùng psql -v preview=1 để xem trước.
BEGIN;
SET LOCAL lock_timeout = '6s';
LOCK TABLE room_categories, room_types, rooms, bookings, booking_items, housekeeping_tasks IN EXCLUSIVE MODE;

CREATE TEMP TABLE tower_tiers ON COMMIT DROP AS
SELECT spec.*, category.id AS category_id, source.id AS source_id, source.base_price,
       source.size_m2, source.bedroom_count, source.cover_image_url,
       source.early_checkin_hourly_fee, source.late_checkout_hourly_fee
FROM (VALUES
    ('STD', 'Tiêu chuẩn', 2, 10),
    ('SUP', 'Cao cấp', 11, 15),
    ('DLX', 'Thượng hạng', 16, 18),
    ('SUT', 'Tổng thống', 19, 19)
) AS spec(category_code, label, first_floor, last_floor)
JOIN room_categories category ON category.code = spec.category_code AND NOT category.is_deleted
JOIN room_types source ON source.code = 'RT_' || spec.category_code
    AND source.room_category_id = category.id AND source.lodging_kind = 'ROOM' AND NOT source.is_deleted
WHERE category.is_active;

CREATE TEMP TABLE tower_layout ON COMMIT DROP AS
SELECT tier.category_code, tier.label, floor.number AS floor,
       (floor.number * 100 + slot.number + 1)::text AS room_number,
       view.code AS view_type, view.label AS view_label, guests.capacity,
       format('TC_%s_%s_%s', tier.category_code, view.code, guests.capacity) AS type_code
FROM tower_tiers tier
CROSS JOIN LATERAL generate_series(tier.first_floor, tier.last_floor) AS floor(number)
CROSS JOIN generate_series(0, 9) AS slot(number)
JOIN (VALUES
    (0, 'OCEAN', 'Hướng biển'),
    (1, 'CITY', 'Hướng phố'),
    (2, 'GARDEN', 'Hướng vườn'),
    (3, 'POOL', 'Hướng hồ bơi'),
    (4, 'MOUNTAIN', 'Hướng núi'),
    (5, 'COURTYARD', 'Hướng sân trong')
) AS view(position, code, label) ON view.position = ((floor.number - 2) * 10 + slot.number) % 6
CROSS JOIN LATERAL (VALUES (2 + ((floor.number - 2) * 2 + slot.number + slot.number / 6) % 3))
    AS guests(capacity);

CREATE TEMP TABLE tower_types ON COMMIT DROP AS
SELECT DISTINCT type_code, category_code, label, view_type, view_label, capacity
FROM tower_layout;

DO $$
BEGIN
    IF (SELECT count(*) FROM tower_tiers) <> 4 OR (SELECT count(*) FROM tower_layout) <> 180
       OR NOT EXISTS (
           SELECT 1 FROM resort_zones
           WHERE id = '00000000-0000-4000-8000-000000000001'
             AND kind = 'BUILDING' AND NOT is_deleted
       ) THEN
        RAISE EXCEPTION 'Thiếu Tòa chính hoặc hạng và loại phòng mặc định. Khởi động backend trước khi nạp.';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM tower_layout plan
        JOIN rooms room ON room.room_number = plan.room_number AND NOT room.is_deleted
        JOIN room_types current_type ON current_type.id = room.room_type_id
        WHERE room.resort_zone_id <> '00000000-0000-4000-8000-000000000001'
           OR room.floor IS DISTINCT FROM plan.floor
           OR (
               current_type.code = plan.type_code
               OR (room.room_number ~ '^[234]0[1-4]$'
                   AND current_type.code = CASE plan.floor
                       WHEN 2 THEN 'RT_SUP' WHEN 3 THEN 'RT_DLX' WHEN 4 THEN 'RT_SUT' END)
           ) IS NOT TRUE
    ) THEN
        RAISE EXCEPTION 'Có mã phòng đã được dùng ngoài danh mục dự kiến. Không ghi đè dữ liệu.';
    END IF;
END $$;

INSERT INTO room_types (
    id, created_at, created_by, version, is_deleted, is_active,
    code, name, description, room_category_id, lodging_kind, bedroom_count,
    max_occupancy, extra_adults_allowed, extra_children_allowed, view_type,
    bed_configuration, base_price, size_m2, cover_image_url,
    early_checkin_hourly_fee, late_checkout_hourly_fee
)
SELECT gen_random_uuid()::text, CURRENT_TIMESTAMP, 'seed-main-building', 0, FALSE, TRUE,
       spec.type_code,
       format('Phòng %s · %s · %s khách', lower(spec.label), lower(spec.view_label), spec.capacity),
       format('Phòng %s tại Tòa chính dành cho tối đa %s khách.', lower(spec.label), spec.capacity),
       tier.category_id, 'ROOM', tier.bedroom_count,
       spec.capacity, 0, 0, spec.view_type,
       CASE spec.capacity
           WHEN 2 THEN '1 giường đôi'
           WHEN 3 THEN '1 giường đôi và 1 giường đơn'
           WHEN 4 THEN '2 giường đôi'
       END,
       tier.base_price, tier.size_m2, tier.cover_image_url,
       tier.early_checkin_hourly_fee, tier.late_checkout_hourly_fee
FROM tower_types spec
JOIN tower_tiers tier USING (category_code)
WHERE NOT EXISTS (
    SELECT 1 FROM room_types current_type WHERE current_type.code = spec.type_code AND NOT current_type.is_deleted
);

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM tower_types spec
        JOIN tower_tiers tier USING (category_code)
        JOIN room_types room_type ON room_type.code = spec.type_code AND NOT room_type.is_deleted
        WHERE NOT room_type.is_active OR room_type.lodging_kind <> 'ROOM'
           OR room_type.room_category_id IS DISTINCT FROM tier.category_id
           OR room_type.max_occupancy <> spec.capacity OR room_type.view_type IS DISTINCT FROM spec.view_type
    ) THEN
        RAISE EXCEPTION 'Một loại phòng có mã nạp trùng với cấu hình khác. Không ghi đè dữ liệu.';
    END IF;
END $$;

INSERT INTO room_type_amenities (room_type_id, amenity)
SELECT room_type.id, amenity.amenity
FROM tower_types spec
JOIN tower_tiers tier USING (category_code)
JOIN room_types room_type ON room_type.code = spec.type_code AND NOT room_type.is_deleted
JOIN room_type_amenities amenity ON amenity.room_type_id = tier.source_id
WHERE NOT EXISTS (
    SELECT 1 FROM room_type_amenities current_amenity
    WHERE current_amenity.room_type_id = room_type.id AND current_amenity.amenity = amenity.amenity
);

CREATE TEMP TABLE tower_room_updates ON COMMIT DROP AS
SELECT room.id, target.id AS type_id, target.view_type, TRUE AS active
FROM tower_layout plan
JOIN rooms room ON room.room_number = plan.room_number AND NOT room.is_deleted
JOIN room_types target ON target.code = plan.type_code AND NOT target.is_deleted
WHERE room.room_type_id IS DISTINCT FROM target.id OR room.view_type IS DISTINCT FROM target.view_type
   OR NOT room.is_active
UNION ALL
SELECT room.id, room.room_type_id, room.view_type, FALSE
FROM rooms room
JOIN room_types room_type ON room.room_type_id = room_type.id
WHERE room.resort_zone_id = '00000000-0000-4000-8000-000000000001' AND room.floor = 1
  AND room.room_number IN ('101', '102', '103', '104') AND room_type.code = 'RT_STD'
  AND room.is_active AND NOT room.is_deleted;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM tower_room_updates update_plan
        JOIN rooms room ON room.id = update_plan.id
        WHERE room.status <> 'VACANT_CLEAN'
           OR EXISTS (SELECT 1 FROM housekeeping_tasks task WHERE task.room_id = room.id AND NOT task.is_deleted)
           OR EXISTS (
               SELECT 1 FROM booking_items item JOIN bookings booking ON booking.id = item.booking_id
               WHERE NOT item.is_deleted AND NOT booking.is_deleted
                 AND (item.room_id = room.id OR
                     (item.room_id IS NULL AND item.room_type_id = room.room_type_id
                      AND booking.status IN ('PENDING', 'CONFIRMED', 'CHECKED_IN')))
           )
    ) THEN
        RAISE EXCEPTION 'Một phòng cần cập nhật có lịch sử đặt, công việc buồng phòng hoặc trạng thái vận hành. Không sửa dữ liệu.';
    END IF;
END $$;

UPDATE rooms room
SET room_type_id = plan.type_id, view_type = plan.view_type, is_active = plan.active,
    updated_at = CURRENT_TIMESTAMP, updated_by = 'seed-main-building', version = room.version + 1
FROM tower_room_updates plan
WHERE room.id = plan.id;

INSERT INTO rooms (
    id, created_at, created_by, version, is_deleted, is_active,
    room_number, floor, view_type, status, resort_zone_id, room_type_id
)
SELECT gen_random_uuid()::text, CURRENT_TIMESTAMP, 'seed-main-building', 0, FALSE, TRUE,
       plan.room_number, plan.floor, plan.view_type, 'VACANT_CLEAN',
       '00000000-0000-4000-8000-000000000001', target.id
FROM tower_layout plan
JOIN room_types target ON target.code = plan.type_code AND NOT target.is_deleted
WHERE NOT EXISTS (
    SELECT 1 FROM rooms room WHERE room.room_number = plan.room_number AND NOT room.is_deleted
);

UPDATE room_categories category
SET name = tier.label, updated_at = CURRENT_TIMESTAMP,
    updated_by = 'seed-main-building', version = category.version + 1
FROM tower_tiers tier
WHERE category.id = tier.category_id AND category.name IS DISTINCT FROM tier.label;

UPDATE room_types source
SET is_active = FALSE, updated_at = CURRENT_TIMESTAMP,
    updated_by = 'seed-main-building', version = source.version + 1
FROM tower_tiers tier
WHERE source.id = tier.source_id AND source.is_active
  AND NOT EXISTS (SELECT 1 FROM rooms room WHERE room.room_type_id = source.id AND room.is_active AND NOT room.is_deleted);

DO $$
BEGIN
    IF (SELECT count(*) FROM rooms WHERE resort_zone_id = '00000000-0000-4000-8000-000000000001'
          AND is_active AND NOT is_deleted) <> 180 THEN
        RAISE EXCEPTION 'Tòa chính có phòng ngoài danh mục dự kiến. Không chốt thay đổi.';
    END IF;
END $$;

SELECT label AS hang, min(floor) AS tu_tang, max(floor) AS den_tang, count(*) AS so_phong
FROM tower_layout GROUP BY category_code, label ORDER BY min(floor);
SELECT floor AS tang, count(*) AS so_phong, count(DISTINCT view_type) AS so_huong_nhin,
       count(*) FILTER (WHERE capacity = 2) AS hai_khach,
       count(*) FILTER (WHERE capacity = 3) AS ba_khach,
       count(*) FILTER (WHERE capacity = 4) AS bon_khach
FROM tower_layout GROUP BY floor ORDER BY floor;

\if :{?preview}
ROLLBACK;
\else
COMMIT;
\endif
