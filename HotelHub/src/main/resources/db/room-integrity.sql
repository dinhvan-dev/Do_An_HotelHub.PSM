-- PostgreSQL. Run after schema-resort.sql in the same transaction.
-- Preserve original spelling for display. Only a soft delete releases the number.
CREATE UNIQUE INDEX IF NOT EXISTS uq_rooms_number_ci
    ON rooms (upper(room_number)) WHERE NOT is_deleted;
DROP INDEX IF EXISTS uq_rooms_number_active;

ALTER TABLE rooms
    DROP CONSTRAINT IF EXISTS ck_rooms_number,
    ADD CONSTRAINT ck_rooms_number CHECK (room_number ~ '^[A-Za-z0-9.-]+$'),
    DROP CONSTRAINT IF EXISTS ck_rooms_floor,
    ADD CONSTRAINT ck_rooms_floor CHECK (floor BETWEEN -5 AND 150),
    DROP CONSTRAINT IF EXISTS ck_rooms_maintenance_note,
    ADD CONSTRAINT ck_rooms_maintenance_note
        CHECK (status <> 'MAINTENANCE' OR coalesce(note, '') ~ '[^[:space:]]'),
    DROP CONSTRAINT IF EXISTS ck_rooms_active,
    ADD CONSTRAINT ck_rooms_active CHECK (
        NOT (is_deleted AND is_active) AND (status <> 'OCCUPIED' OR is_active)
    );

-- Historical stays keep their original room and type even after a soft delete.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_constraint WHERE conrelid = 'booking_items'::regclass
                   AND conname = 'fk_booking_items_room') THEN
        ALTER TABLE booking_items ADD CONSTRAINT fk_booking_items_room
            FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE RESTRICT;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_constraint WHERE conrelid = 'booking_items'::regclass
                   AND conname = 'fk_booking_items_room_type') THEN
        ALTER TABLE booking_items ADD CONSTRAINT fk_booking_items_room_type
            FOREIGN KEY (room_type_id) REFERENCES room_types(id) ON DELETE RESTRICT;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_constraint WHERE conrelid = 'housekeeping_tasks'::regclass
                   AND conname = 'fk_housekeeping_tasks_room') THEN
        ALTER TABLE housekeeping_tasks ADD CONSTRAINT fk_housekeeping_tasks_room
            FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE RESTRICT;
    END IF;
    IF EXISTS (SELECT FROM rooms r JOIN resort_zones z ON z.id = r.resort_zone_id
               WHERE z.kind = 'BUILDING' AND r.floor IS NULL) THEN
        RAISE EXCEPTION 'Building rooms require a floor' USING ERRCODE = '23514';
    END IF;
END $$;

CREATE OR REPLACE FUNCTION check_room_changes() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.floor IS NULL AND EXISTS (
        SELECT FROM resort_zones WHERE id = NEW.resort_zone_id AND kind = 'BUILDING'
    ) THEN
        RAISE EXCEPTION 'Building rooms require a floor' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'UPDATE' AND (NEW.room_type_id <> OLD.room_type_id
            OR (NEW.is_deleted AND NOT OLD.is_deleted) OR (OLD.is_active AND NOT NEW.is_active)) THEN
        IF OLD.status = 'OCCUPIED' OR EXISTS (
            SELECT FROM booking_items i JOIN bookings b ON b.id = i.booking_id
            WHERE i.room_id = OLD.id AND NOT i.is_deleted AND NOT b.is_deleted
              AND b.status IN ('PENDING', 'CONFIRMED', 'CHECKED_IN')
        ) THEN
            RAISE EXCEPTION 'Room is occupied or reserved' USING ERRCODE = '23514';
        END IF;
        IF (NEW.is_deleted OR NOT NEW.is_active) AND EXISTS (
            SELECT FROM housekeeping_tasks WHERE room_id = OLD.id AND NOT is_deleted
              AND task_status IN ('PENDING', 'IN_PROGRESS')
        ) THEN
            RAISE EXCEPTION 'Room has unfinished housekeeping tasks' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE TRIGGER trg_check_room_changes
    BEFORE INSERT OR UPDATE OF floor, resort_zone_id, is_deleted, is_active, room_type_id
    ON rooms FOR EACH ROW EXECUTE FUNCTION check_room_changes();

CREATE OR REPLACE FUNCTION check_zone_floors() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.kind = 'BUILDING' AND EXISTS (
        SELECT FROM rooms WHERE resort_zone_id = NEW.id AND floor IS NULL
    ) THEN
        RAISE EXCEPTION 'Building rooms require a floor' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE TRIGGER trg_check_zone_floors
    BEFORE UPDATE OF kind ON resort_zones FOR EACH ROW EXECUTE FUNCTION check_zone_floors();

-- A foreign key alone would allow a new reservation for an archived room.
-- Unassigned items and completed stays do not consume current inventory.
CREATE OR REPLACE FUNCTION check_room_assignment() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    assigned rooms%ROWTYPE;
BEGIN
    IF NEW.room_id IS NOT NULL AND NOT NEW.is_deleted AND EXISTS (
        SELECT FROM bookings WHERE id = NEW.booking_id AND NOT is_deleted
          AND status IN ('PENDING', 'CONFIRMED', 'CHECKED_IN')
    ) THEN
        SELECT * INTO assigned FROM rooms WHERE id = NEW.room_id FOR SHARE;
        IF FOUND AND (assigned.is_deleted OR NOT assigned.is_active
                      OR assigned.room_type_id <> NEW.room_type_id) THEN
            RAISE EXCEPTION 'Assigned room is inactive or has the wrong type' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE TRIGGER trg_check_room_assignment
    AFTER INSERT OR UPDATE OF room_id, room_type_id, booking_id, is_deleted
    ON booking_items FOR EACH ROW EXECUTE FUNCTION check_room_assignment();
