ALTER TABLE rooms ADD COLUMN IF NOT EXISTS cover_image_url varchar(500);

CREATE TABLE IF NOT EXISTS room_images (
    room_id varchar(255) NOT NULL REFERENCES rooms (id),
    display_order integer NOT NULL,
    image_url varchar(500) NOT NULL,
    PRIMARY KEY (room_id, display_order)
);

ALTER TABLE room_types ALTER COLUMN cover_image_url TYPE varchar(500);
ALTER TABLE room_type_images ALTER COLUMN image_url TYPE varchar(500);
