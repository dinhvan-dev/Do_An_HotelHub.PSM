CREATE TABLE IF NOT EXISTS assistant_booking_drafts (
    id VARCHAR(36) PRIMARY KEY,
    owner_id VARCHAR(128) NOT NULL,
    room_type_id VARCHAR(128) NOT NULL,
    room_type_name TEXT NOT NULL,
    check_in_date DATE NOT NULL,
    check_out_date DATE NOT NULL CHECK (check_out_date > check_in_date),
    adults INTEGER NOT NULL CHECK (adults BETWEEN 1 AND 10),
    children INTEGER NOT NULL CHECK (children BETWEEN 0 AND 6),
    base_price_per_night NUMERIC(14, 2) NOT NULL CHECK (base_price_per_night >= 0),
    expires_at TIMESTAMPTZ NOT NULL,
    booking_id VARCHAR(255) UNIQUE REFERENCES bookings (id)
);
