-- Các mã phân khu này được dùng khi nạp phòng Tòa chính và hai căn demo.
INSERT INTO resort_zones (id, name, kind, created_at, version, is_deleted)
VALUES
    ('00000000-0000-4000-8000-000000000001', 'Tòa chính', 'BUILDING', CURRENT_TIMESTAMP, 0, FALSE),
    ('00000000-0000-4000-8000-000000000002', 'Khu Villa ven biển', 'STANDALONE', CURRENT_TIMESTAMP, 0, FALSE),
    ('00000000-0000-4000-8000-000000000003', 'Khu Bungalow vườn', 'STANDALONE', CURRENT_TIMESTAMP, 0, FALSE)
ON CONFLICT (id) DO NOTHING;
