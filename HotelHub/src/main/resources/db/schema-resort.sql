-- Hibernate creates the tables before this script runs.
ALTER TABLE bookings
    ADD COLUMN IF NOT EXISTS expected_check_in_time TIME,
    ADD COLUMN IF NOT EXISTS expected_check_out_time TIME;

CREATE UNIQUE INDEX IF NOT EXISTS uq_resort_zones_name
    ON resort_zones (LOWER(name));

CREATE UNIQUE INDEX IF NOT EXISTS uq_room_categories_code_active
    ON room_categories (code) WHERE is_deleted = FALSE;

CREATE UNIQUE INDEX IF NOT EXISTS uq_room_types_code_active
    ON room_types (code) WHERE is_deleted = FALSE;

CREATE UNIQUE INDEX IF NOT EXISTS uq_rooms_number_active
    ON rooms (room_number) WHERE is_deleted = FALSE;

-- Backfill rooms created before the resort introduced zones.
UPDATE rooms
SET resort_zone_id = '00000000-0000-4000-8000-000000000001'
WHERE resort_zone_id IS NULL;

ALTER TABLE rooms
    ALTER COLUMN resort_zone_id SET NOT NULL,
    ALTER COLUMN floor DROP NOT NULL,
    DROP CONSTRAINT IF EXISTS rooms_status_check,
    ADD CONSTRAINT rooms_status_check
        CHECK (status IN ('VACANT_CLEAN', 'VACANT_DIRTY', 'CLEANING', 'OCCUPIED', 'MAINTENANCE'));

ALTER TABLE housekeeping_tasks
    DROP CONSTRAINT IF EXISTS housekeeping_tasks_task_type_check,
    ADD CONSTRAINT housekeeping_tasks_task_type_check
        CHECK (task_type IN ('CHECKOUT_CLEAN', 'STAYOVER_CLEAN', 'DEEP_CLEAN', 'INSPECTION', 'MINIBAR_CHECK'));

CREATE UNIQUE INDEX IF NOT EXISTS idx_hk_active_minibar_booking_room
    ON housekeeping_tasks (booking_id, room_id)
    WHERE task_type = 'MINIBAR_CHECK' AND task_status <> 'CANCELLED' AND NOT is_deleted;

ALTER TABLE payments
    DROP CONSTRAINT IF EXISTS payments_payment_method_check,
    ADD CONSTRAINT payments_payment_method_check
        CHECK (payment_method IN ('VN_PAY', 'CASH', 'WALLET', 'BANK_TRANSFER')),
    DROP CONSTRAINT IF EXISTS payments_payment_type_check,
    ADD CONSTRAINT payments_payment_type_check
        CHECK (payment_type IN ('DEPOSIT', 'FULL_PAYMENT', 'SETTLEMENT', 'REFUND', 'ADDITIONAL'));
