-- Apply before starting with ddl-auto=validate. Development uses Hibernate update.
CREATE TABLE IF NOT EXISTS room_favorites (
    user_id varchar(255) NOT NULL,
    room_type_id varchar(255) NOT NULL,
    PRIMARY KEY (user_id, room_type_id)
);
CREATE TABLE IF NOT EXISTS room_reviews (
    user_id varchar(255) NOT NULL,
    room_type_id varchar(255) NOT NULL,
    rating integer NOT NULL CHECK (rating BETWEEN 1 AND 5),
    feedback varchar(1000) NOT NULL,
    reviewed_at timestamp with time zone NOT NULL,
    PRIMARY KEY (user_id, room_type_id)
);
CREATE INDEX IF NOT EXISTS idx_room_reviews_recent ON room_reviews (room_type_id, reviewed_at);
