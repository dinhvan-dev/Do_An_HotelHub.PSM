ALTER TABLE rooms
    DROP CONSTRAINT IF EXISTS rooms_status_check,
    ADD CONSTRAINT rooms_status_check
        CHECK (status IN ('VACANT_CLEAN', 'VACANT_DIRTY', 'CLEANING', 'OCCUPIED', 'MAINTENANCE'));

ALTER TABLE housekeeping_tasks
    ADD COLUMN IF NOT EXISTS booking_id VARCHAR(255),
    ADD COLUMN IF NOT EXISTS minibar_items JSONB,
    ADD COLUMN IF NOT EXISTS minibar_posted_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS inspection_passed BOOLEAN,
    ADD COLUMN IF NOT EXISTS completion_notes VARCHAR(500),
    DROP CONSTRAINT IF EXISTS housekeeping_tasks_task_type_check,
    ADD CONSTRAINT housekeeping_tasks_task_type_check
        CHECK (task_type IN ('CHECKOUT_CLEAN', 'STAYOVER_CLEAN', 'DEEP_CLEAN', 'INSPECTION', 'MINIBAR_CHECK'));

CREATE UNIQUE INDEX IF NOT EXISTS idx_hk_active_minibar_booking_room
    ON housekeeping_tasks (booking_id, room_id)
    WHERE task_type = 'MINIBAR_CHECK' AND task_status <> 'CANCELLED' AND NOT is_deleted;
