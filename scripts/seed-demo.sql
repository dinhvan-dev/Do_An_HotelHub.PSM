-- ============================================================================
-- HOTELHUB PMS - SCRIPT BƠM DỮ LIỆU MẪU KIỂM THỬ (SEED DEMO DATA)
-- ============================================================================
-- - Toàn bộ ID đều dùng chuẩn UUID v4 (khớp 100% với JPA GenerationType.UUID).
-- - Tên nhân viên, khách hàng, email, mã đơn & mã thanh toán chuẩn thực tế.
-- - Chống chèn trùng (chạy nhiều lần vẫn an toàn).
-- - Để xóa sạch dữ liệu mẫu này (giữ nguyên dữ liệu thật), chạy: clean-demo.sql
--
-- Cách chạy bằng PowerShell:
--   $env:PGPASSWORD="123456"
--   & "C:\Program Files\PostgreSQL\18\bin\psql.exe" -h 127.0.0.1 -p 5432 -U postgres -d hotelhub -f "D:\Do_An\HotelHub\scripts\seed-demo.sql"
--
-- Hoặc mở file này trong pgAdmin 4 -> chọn database "hotelhub" -> Query Tool -> bấm Execute (F5).
-- ============================================================================

SET client_encoding = 'UTF8';

DO $$
DECLARE
    v_admin_hash TEXT;
    v_rt_std TEXT;
    v_rt_sup TEXT;
    v_rt_dlx TEXT;
    v_rt_sut TEXT;
    v_r104 TEXT;
    v_r201 TEXT;
    v_r301 TEXT;
    v_r304 TEXT;
    v_r404 TEXT;

    -- UUID chuẩn v4 cho 4 nhân viên
    u_manager      CONSTANT TEXT := 'a5fb6e0c-0515-482f-b621-c4cb7aca9477';
    u_receptionist CONSTANT TEXT := '582747e7-ac0a-4290-a2f3-6e1e3c7d81d8';
    u_housekeeper  CONSTANT TEXT := '7dbbc679-de66-4a36-af90-d75a87a0d3a2';
    u_accountant   CONSTANT TEXT := '5e8461b6-d175-4fb6-aa6e-b5cf52c62fd1';

    -- UUID chuẩn v4 cho 8 khách hàng
    g_01 CONSTANT TEXT := 'f7848135-5351-43d7-8b83-fde4b25b2f12'; -- Nguyễn Hoàng Anh (VIP)
    g_02 CONSTANT TEXT := '26640975-3618-4f2b-96b9-6e287f7cd9aa'; -- Trần Ngọc Mai (VIP)
    g_03 CONSTANT TEXT := '7c8f8c18-ce18-4f1d-bec8-971e88db47aa'; -- Lê Quốc Bảo
    g_04 CONSTANT TEXT := '4190b401-61fd-417b-818d-8670a6ba2b46'; -- Phạm Thu Thảo
    g_05 CONSTANT TEXT := '67b8a814-906f-4801-8f54-f7d90ee74257'; -- Đỗ Minh Khôi
    g_06 CONSTANT TEXT := 'f66fa996-c8b8-4acc-a4da-e6706001895a'; -- Vũ Minh Tuấn
    g_07 CONSTANT TEXT := '66d5ec2c-93ba-472a-b423-e3148f4fdcfc'; -- Hoàng Lan Anh
    g_08 CONSTANT TEXT := '27343e8b-fa29-4d1c-8d18-fb97ab54e9c9'; -- Bùi Đức Thắng (BLACKLISTED)

    -- UUID chuẩn v4 cho 14 đơn đặt phòng
    bk_01 CONSTANT TEXT := '12440891-e8f7-4b9f-949f-5c610f8930d0';
    bk_02 CONSTANT TEXT := 'eeab3a6b-ca04-4598-8caa-1d03551739a3';
    bk_03 CONSTANT TEXT := '5bbd0a97-e5d7-4ea8-a55a-105ba3d376f5';
    bk_04 CONSTANT TEXT := '4f40ef3a-c18b-4713-9d14-e607e626668e';
    bk_05 CONSTANT TEXT := 'c4f25575-82b5-408a-a214-e34d6a8678ed';
    bk_06 CONSTANT TEXT := '5e6b159b-214d-41ad-a310-b1e7adc861ee';
    bk_07 CONSTANT TEXT := '12f93023-4727-4caf-9265-3134e3e08b46';
    bk_08 CONSTANT TEXT := 'cf394c2a-651e-485d-a807-e4ebc0023131';
    bk_09 CONSTANT TEXT := '535f2c04-5de0-4560-bd7d-1c980016cd0e';
    bk_10 CONSTANT TEXT := '2309c29f-1ea6-4d9b-92fe-da5a582079d2';
    bk_11 CONSTANT TEXT := '90be4fb4-5859-4ad4-ac62-58206d50a09a';
    bk_12 CONSTANT TEXT := '2f5d0f89-6d5a-46aa-b320-43b69b3e29a4';
    bk_13 CONSTANT TEXT := '1582f9ef-d0bf-484f-957c-5c2919361f85';
    bk_14 CONSTANT TEXT := '9eead8ea-728e-46c9-a8fa-087ede2b5118';
BEGIN
    -- 1. Lấy hash mật khẩu BCrypt của tài khoản admin (mật khẩu: admin123@)
    SELECT password INTO v_admin_hash FROM users WHERE username = 'admin' LIMIT 1;
    IF v_admin_hash IS NULL THEN
        RAISE EXCEPTION 'Không tìm thấy tài khoản admin! Hãy chạy Backend Spring Boot ít nhất 1 lần trước khi chạy script này.';
    END IF;

    -- 2. Lấy UUID các loại phòng & phòng vật lý hiện có
    SELECT id INTO v_rt_std FROM room_types WHERE code = 'RT_STD' AND is_deleted = false LIMIT 1;
    SELECT id INTO v_rt_sup FROM room_types WHERE code = 'RT_SUP' AND is_deleted = false LIMIT 1;
    SELECT id INTO v_rt_dlx FROM room_types WHERE code = 'RT_DLX' AND is_deleted = false LIMIT 1;
    SELECT id INTO v_rt_sut FROM room_types WHERE code = 'RT_SUT' AND is_deleted = false LIMIT 1;

    IF v_rt_std IS NULL OR v_rt_sup IS NULL OR v_rt_dlx IS NULL OR v_rt_sut IS NULL THEN
        RAISE EXCEPTION 'Chưa có đủ 4 loại phòng (RT_STD, RT_SUP, RT_DLX, RT_SUT)! Hãy chạy Backend trước.';
    END IF;

    SELECT id INTO v_r104 FROM rooms WHERE room_number = '104' AND is_deleted = false LIMIT 1;
    SELECT id INTO v_r201 FROM rooms WHERE room_number = '201' AND is_deleted = false LIMIT 1;
    SELECT id INTO v_r301 FROM rooms WHERE room_number = '301' AND is_deleted = false LIMIT 1;
    SELECT id INTO v_r304 FROM rooms WHERE room_number = '304' AND is_deleted = false LIMIT 1;
    SELECT id INTO v_r404 FROM rooms WHERE room_number = '404' AND is_deleted = false LIMIT 1;

    -- ========================================================================
    -- A. 4 TÀI KHOẢN NHÂN VIÊN (Mật khẩu chung: admin123@)
    -- ========================================================================
    INSERT INTO users (id, username, password, email, full_name, phone_number, status, is_deleted, version, created_at, created_by)
    VALUES
        (u_manager,      'nguyenmanh',   v_admin_hash, 'manh.nguyen@hotelhub.com', 'Nguyễn Đức Mạnh',  '0904182610', 'ACTIVE', false, 0, NOW() - INTERVAL '30 days', 'admin'),
        (u_receptionist, 'tranthuha',    v_admin_hash, 'ha.tran@hotelhub.com',     'Trần Thị Thu Hà',  '0908274519', 'ACTIVE', false, 0, NOW() - INTERVAL '30 days', 'admin'),
        (u_housekeeper,  'lequanghuy',   v_admin_hash, 'huy.le@hotelhub.com',      'Lê Quang Huy',     '0903619482', 'ACTIVE', false, 0, NOW() - INTERVAL '30 days', 'admin'),
        (u_accountant,   'phamngoclinh', v_admin_hash, 'linh.pham@hotelhub.com',   'Phạm Ngọc Linh',   '0909451723', 'ACTIVE', false, 0, NOW() - INTERVAL '30 days', 'admin')
    ON CONFLICT (username) DO NOTHING;

    INSERT INTO user_roles (user_id, role)
    SELECT id, 'MANAGER'      FROM users WHERE username = 'nguyenmanh'   ON CONFLICT DO NOTHING;
    INSERT INTO user_roles (user_id, role)
    SELECT id, 'RECEPTIONIST' FROM users WHERE username = 'tranthuha'    ON CONFLICT DO NOTHING;
    INSERT INTO user_roles (user_id, role)
    SELECT id, 'HOUSEKEEPER'  FROM users WHERE username = 'lequanghuy'   ON CONFLICT DO NOTHING;
    INSERT INTO user_roles (user_id, role)
    SELECT id, 'ACCOUNTANT'   FROM users WHERE username = 'phamngoclinh' ON CONFLICT DO NOTHING;

    -- ========================================================================
    -- B. 8 KHÁCH HÀNG (Tên người thật, gồm Khách thường, VIP & Blacklist)
    -- ========================================================================
    INSERT INTO guests (id, full_name, phone_number, email, id_type, id_number, gender, nationality, address, status, is_vip, total_stays, preferences, blacklist_reason, is_deleted, version, created_at, created_by)
    VALUES
        (g_01, 'Nguyễn Hoàng Anh', '0912845721', 'hoanganh.nguyen95@gmail.com', 'CITIZEN_ID', '001095018423', 'MALE',   'Việt Nam', '24 Lý Thường Kiệt, Hoàn Kiếm, Hà Nội',       'ACTIVE',      true,  14, 'Thích tầng cao, yên tĩnh', NULL, false, 0, NOW() - INTERVAL '25 days', 'tranthuha'),
        (g_02, 'Trần Ngọc Mai',    '0938471209', 'ngocmai.tran96@gmail.com',    'CITIZEN_ID', '079196024815', 'FEMALE', 'Việt Nam', '118 Nguyễn Đình Chiểu, Quận 3, TP.HCM',      'ACTIVE',      true,  11, 'Phòng ban công hướng biển', NULL, false, 0, NOW() - INTERVAL '20 days', 'tranthuha'),
        (g_03, 'Lê Quốc Bảo',      '0905632184', 'quocbao.le94@gmail.com',      'CITIZEN_ID', '048094007291', 'MALE',   'Việt Nam', '56 Bạch Đằng, Hải Châu, Đà Nẵng',            'ACTIVE',      false, 3,  'Nhận phòng sớm nếu có phòng trống', NULL, false, 0, NOW() - INTERVAL '18 days', 'tranthuha'),
        (g_04, 'Phạm Thu Thảo',    '0987314652', 'thuthao.pham98@gmail.com',    'CITIZEN_ID', '031198015364', 'FEMALE', 'Việt Nam', '89 Lạch Tray, Ngô Quyền, Hải Phòng',         'ACTIVE',      false, 2,  'Cần thêm gối mềm', NULL, false, 0, NOW() - INTERVAL '15 days', 'tranthuha'),
        (g_05, 'Đỗ Minh Khôi',     '0918294037', 'minhkhoi.do91@gmail.com',     'PASSPORT',   'C8842195',     'MALE',   'Việt Nam', '42 Phan Bội Châu, TP. Huế',                  'ACTIVE',      false, 4,  'Giường King, không hút thuốc', NULL, false, 0, NOW() - INTERVAL '12 days', 'tranthuha'),
        (g_06, 'Vũ Minh Tuấn',     '0974520813', 'minhtuan.vu92@gmail.com',     'CITIZEN_ID', '056092009147', 'MALE',   'Việt Nam', '75 Trần Phú, Lộc Thọ, Nha Trang',            'ACTIVE',      false, 1,  'Đi cùng gia đình, cần 2 phòng gần nhau', NULL, false, 0, NOW() - INTERVAL '10 days', 'tranthuha'),
        (g_07, 'Hoàng Lan Anh',    '0946108395', 'lananh.hoang99@gmail.com',    'CITIZEN_ID', '092199011852', 'FEMALE', 'Việt Nam', '19 Hòa Bình, Ninh Kiều, Cần Thơ',            'ACTIVE',      false, 2,  NULL, NULL, false, 0, NOW() - INTERVAL '7 days', 'tranthuha'),
        (g_08, 'Bùi Đức Thắng',    '0963827410', 'ducthang.bui90@gmail.com',    'CITIZEN_ID', '074090006439', 'MALE',   'Việt Nam', '102 Đại lộ Bình Dương, Thủ Dầu Một',         'BLACKLISTED', false, 1,  NULL, 'Gây mất trật tự và không thanh toán phụ phí hư hại tài sản phòng', false, 0, NOW() - INTERVAL '30 days', 'nguyenmanh')
    ON CONFLICT (id) DO NOTHING;

    -- ========================================================================
    -- C. 14 ĐƠN ĐẶT PHÒNG TRẢI ĐỀU 14 NGÀY (Đủ mọi trạng thái)
    -- ========================================================================
    INSERT INTO bookings (id, booking_code, guest_id, check_in_date, check_out_date, status, source_type, total_amount, deposit_amount, floor_preference, prefer_adjacent_rooms, prefer_quiet_room, special_requests, cancel_reason, cancelled_at, is_deleted, version, created_at, created_by)
    VALUES
        -- 8 đơn đã CHECKED_OUT (tạo biểu đồ doanh thu 7/14/30 ngày & % tăng trưởng)
        (bk_01, 'BK-' || to_char(CURRENT_DATE - 13, 'YYYYMMDD') || '-0101', g_01, CURRENT_DATE - 13, CURRENT_DATE - 11, 'CHECKED_OUT', 'WEBSITE', 3000000,  900000, 'HIGH', false, true,  'Phòng view biển', NULL, NULL, false, 0, NOW() - INTERVAL '14 days', 'tranthuha'),
        (bk_02, 'BK-' || to_char(CURRENT_DATE - 10, 'YYYYMMDD') || '-0102', g_02, CURRENT_DATE - 10, CURRENT_DATE - 8,  'CHECKED_OUT', 'WEBSITE', 5600000, 1680000, 'HIGH', false, true,  'Đưa đón sân bay', NULL, NULL, false, 0, NOW() - INTERVAL '11 days', 'tranthuha'),
        (bk_03, 'BK-' || to_char(CURRENT_DATE - 8,  'YYYYMMDD') || '-0103', g_03, CURRENT_DATE - 8,  CURRENT_DATE - 6,  'CHECKED_OUT', 'DIRECT',  1700000,  510000, 'ANY',  false, false, NULL, NULL, NULL, false, 0, NOW() - INTERVAL '9 days',  'tranthuha'),
        (bk_04, 'BK-' || to_char(CURRENT_DATE - 6,  'YYYYMMDD') || '-0104', g_04, CURRENT_DATE - 6,  CURRENT_DATE - 4,  'CHECKED_OUT', 'WEBSITE', 1000000,  300000, 'LOW',  false, false, NULL, NULL, NULL, false, 0, NOW() - INTERVAL '7 days',  'tranthuha'),
        (bk_05, 'BK-' || to_char(CURRENT_DATE - 5,  'YYYYMMDD') || '-0105', g_05, CURRENT_DATE - 5,  CURRENT_DATE - 3,  'CHECKED_OUT', 'DIRECT',  3000000,  900000, 'HIGH', false, true,  'Yêu cầu yên tĩnh', NULL, NULL, false, 0, NOW() - INTERVAL '6 days',  'tranthuha'),
        (bk_06, 'BK-' || to_char(CURRENT_DATE - 4,  'YYYYMMDD') || '-0106', g_01, CURRENT_DATE - 4,  CURRENT_DATE - 2,  'CHECKED_OUT', 'WEBSITE', 5600000, 1680000, 'HIGH', false, true,  'Khách VIP quay lại', NULL, NULL, false, 0, NOW() - INTERVAL '5 days',  'tranthuha'),
        (bk_07, 'BK-' || to_char(CURRENT_DATE - 3,  'YYYYMMDD') || '-0107', g_07, CURRENT_DATE - 3,  CURRENT_DATE - 1,  'CHECKED_OUT', 'DIRECT',  1700000,  510000, 'ANY',  false, false, NULL, NULL, NULL, false, 0, NOW() - INTERVAL '4 days',  'tranthuha'),
        (bk_08, 'BK-' || to_char(CURRENT_DATE - 2,  'YYYYMMDD') || '-0108', g_02, CURRENT_DATE - 2,  CURRENT_DATE,      'CHECKED_OUT', 'WEBSITE', 3000000,  900000, 'HIGH', false, false, 'Trả phòng sáng nay', NULL, NULL, false, 0, NOW() - INTERVAL '3 days',  'tranthuha'),

        -- 2 đơn đang CHECKED_IN (đang ở thực tế trên sơ đồ phòng 201 và 301)
        (bk_09, 'BK-' || to_char(CURRENT_DATE - 1,  'YYYYMMDD') || '-0109', g_03, CURRENT_DATE - 1,  CURRENT_DATE + 1,  'CHECKED_IN',  'DIRECT',  1700000,  510000, 'ANY',  false, false, 'Đã cọc 30%, còn dư nợ tiền phòng và Minibar', NULL, NULL, false, 0, NOW() - INTERVAL '15 minutes', 'tranthuha'),
        (bk_10, 'BK-' || to_char(CURRENT_DATE - 1,  'YYYYMMDD') || '-0110', g_05, CURRENT_DATE - 1,  CURRENT_DATE + 1,  'CHECKED_IN',  'WEBSITE', 3000000,  900000, 'HIGH', false, true,  'Đã thanh toán đủ 100%, chuẩn bị trả phòng', NULL, NULL, false, 0, NOW() - INTERVAL '10 minutes', 'tranthuha'),

        -- 2 đơn CONFIRMED đến HÔM NAY (chưa gán phòng -> test Auto-Assign Check-in)
        (bk_11, 'BK-' || to_char(CURRENT_DATE,      'YYYYMMDD') || '-0111', g_06, CURRENT_DATE,      CURRENT_DATE + 2,  'CONFIRMED',   'WEBSITE', 2000000,  600000, 'LOW',  true,  false, 'Gia đình đặt 2 phòng cần xếp cạnh nhau tầng thấp', NULL, NULL, false, 0, NOW() - INTERVAL '5 minutes',  'tranthuha'),
        (bk_12, 'BK-' || to_char(CURRENT_DATE,      'YYYYMMDD') || '-0112', g_01, CURRENT_DATE,      CURRENT_DATE + 2,  'CONFIRMED',   'WEBSITE', 3000000,  900000, 'HIGH', false, true,  'Cần phòng tầng cao thật yên tĩnh', NULL, NULL, false, 0, NOW() - INTERVAL '2 minutes',  'tranthuha'),

        -- 1 đơn CANCELLED (có hoàn cọc) & 1 đơn NO_SHOW
        (bk_13, 'BK-' || to_char(CURRENT_DATE + 3,  'YYYYMMDD') || '-0113', g_04, CURRENT_DATE + 3,  CURRENT_DATE + 5,  'CANCELLED',   'WEBSITE', 1700000,  510000, 'ANY',  false, false, NULL, 'Khách thay đổi lịch công tác', NOW() - INTERVAL '1 day', false, 0, NOW() - INTERVAL '3 days', 'tranthuha'),
        (bk_14, 'BK-' || to_char(CURRENT_DATE - 2,  'YYYYMMDD') || '-0114', g_07, CURRENT_DATE - 2,  CURRENT_DATE - 1,  'NO_SHOW',     'WEBSITE',  500000,  150000, 'ANY',  false, false, '[NO-SHOW NOTE]: Khách không đến nhận phòng', NULL, NULL, false, 0, NOW() - INTERVAL '5 days', 'tranthuha')
    ON CONFLICT (id) DO NOTHING;

    -- ========================================================================
    -- D. CHI TIẾT PHÒNG TRONG ĐƠN (booking_items)
    -- ========================================================================
    INSERT INTO booking_items (id, booking_id, room_type_id, room_id, nightly_rate, subtotal, adults, children, is_deleted, version, created_at, created_by)
    VALUES
        ('9f2e78b9-020f-4b81-8536-d4a982c8b347', bk_01, v_rt_dlx, NULL,   1500000, 3000000, 2, 0, false, 0, NOW() - INTERVAL '14 days', 'tranthuha'),
        ('bdd63a44-d976-40ca-960b-932bd23ecda4', bk_02, v_rt_sut, NULL,   2800000, 5600000, 2, 1, false, 0, NOW() - INTERVAL '11 days', 'tranthuha'),
        ('76a4f970-db47-47cc-95a4-1edb5b60e77e', bk_03, v_rt_sup, NULL,    850000, 1700000, 2, 0, false, 0, NOW() - INTERVAL '9 days',  'tranthuha'),
        ('97a31d26-6de7-4066-ae7b-a85b6d0a9a5c', bk_04, v_rt_std, NULL,    500000, 1000000, 2, 0, false, 0, NOW() - INTERVAL '7 days',  'tranthuha'),
        ('60e6e8b8-e7ab-4e0e-a82c-ede97ad9a939', bk_05, v_rt_dlx, NULL,   1500000, 3000000, 2, 0, false, 0, NOW() - INTERVAL '6 days',  'tranthuha'),
        ('a888209f-e9e6-41df-b85e-65c676fcca75', bk_06, v_rt_sut, NULL,   2800000, 5600000, 3, 0, false, 0, NOW() - INTERVAL '5 days',  'tranthuha'),
        ('4df76903-7e01-4d47-b480-a086681e49c0', bk_07, v_rt_sup, NULL,    850000, 1700000, 2, 0, false, 0, NOW() - INTERVAL '4 days',  'tranthuha'),
        ('52fbbbdd-012e-4440-ab85-08023cfcfceb', bk_08, v_rt_dlx, NULL,   1500000, 3000000, 2, 1, false, 0, NOW() - INTERVAL '3 days',  'tranthuha'),
        -- Đang CHECKED_IN -> gán phòng 201 và 301
        ('1e38a53b-6f8d-45a2-8611-0bea2d90236e', bk_09, v_rt_sup, v_r201,  850000, 1700000, 2, 0, false, 0, NOW() - INTERVAL '2 days',  'tranthuha'),
        ('5d98ede3-e03a-45d0-a375-f7ec6d691603', bk_10, v_rt_dlx, v_r301, 1500000, 3000000, 2, 0, false, 0, NOW() - INTERVAL '2 days',  'tranthuha'),
        -- Sắp đến hôm nay (CONFIRMED, room_id = NULL để test Auto-Assign)
        ('5b12fcb7-3bf7-4b52-801d-02402b59d7cc', bk_11, v_rt_std, NULL,    500000, 1000000, 2, 0, false, 0, NOW() - INTERVAL '1 day',   'tranthuha'),
        ('70bdae6e-4495-4778-82e2-fbc9e19e3fa4', bk_11, v_rt_std, NULL,    500000, 1000000, 2, 0, false, 0, NOW() - INTERVAL '1 day',   'tranthuha'),
        ('67a760fb-80ae-401e-a088-619f1eb8b6ed', bk_12, v_rt_dlx, NULL,   1500000, 3000000, 2, 0, false, 0, NOW() - INTERVAL '6 hours', 'tranthuha'),
        -- Cancelled & No-show
        ('7dc15b08-9501-4c1c-bee3-ec2f340ebbd5', bk_13, v_rt_sup, NULL,    850000, 1700000, 2, 0, false, 0, NOW() - INTERVAL '3 days',  'tranthuha'),
        ('31cb9b15-0d0b-443e-babb-15d1cdde4630', bk_14, v_rt_std, NULL,    500000,  500000, 1, 0, false, 0, NOW() - INTERVAL '5 days',  'tranthuha')
    ON CONFLICT (id) DO NOTHING;

    -- ========================================================================
    -- E. SỔ PHỤ HÓA ĐƠN & PHỤ PHÍ (booking_charges)
    -- ========================================================================
    INSERT INTO booking_charges (id, booking_id, charge_type, description, unit_price, quantity, amount, note, is_deleted, version, created_at, created_by)
    VALUES
        ('ac84f9e9-99f1-4a1b-ad04-16c27c01f1f6', bk_01, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      3000000, 1, 3000000, NULL, false, 0, NOW() - INTERVAL '14 days', 'tranthuha'),
        ('327c27be-227d-4acb-956d-89bca4736340', bk_01, 'MINIBAR',       'Nước suối & Bia Heineken',     80000, 2,  160000, 'Minibar phòng', false, 0, NOW() - INTERVAL '12 days', 'tranthuha'),
        ('9311d7cb-f0db-43d0-89b2-7e5f3fde0254', bk_02, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      5600000, 1, 5600000, NULL, false, 0, NOW() - INTERVAL '11 days', 'tranthuha'),
        ('36d60776-d008-4e08-83d6-3e189d6c5c32', bk_02, 'LAUNDRY',       'Dịch vụ giặt ủi cao cấp',     250000, 1,  250000, NULL, false, 0, NOW() - INTERVAL '9 days',  'tranthuha'),
        ('90b47dc2-dc4d-4f1a-ab3d-fcc2fe8c1af7', bk_03, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      1700000, 1, 1700000, NULL, false, 0, NOW() - INTERVAL '9 days',  'tranthuha'),
        ('2610577c-7ac9-4367-bd30-60fc64b62fe7', bk_04, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      1000000, 1, 1000000, NULL, false, 0, NOW() - INTERVAL '7 days',  'tranthuha'),
        ('46b178bb-26cf-4663-a1dc-8c0148f97cd9', bk_05, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      3000000, 1, 3000000, NULL, false, 0, NOW() - INTERVAL '6 days',  'tranthuha'),
        ('ca9776ee-c3d5-460f-b631-374eb25db58d', bk_06, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      5600000, 1, 5600000, NULL, false, 0, NOW() - INTERVAL '5 days',  'tranthuha'),
        ('e499111f-ffc0-4bb9-850c-05d5f55892c8', bk_06, 'LATE_CHECKOUT', 'Phụ thu trả phòng trễ 2 giờ', 150000, 2,  300000, NULL, false, 0, NOW() - INTERVAL '2 days',  'tranthuha'),
        ('b70584c0-fec5-4520-8172-86e661fd1f47', bk_07, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      1700000, 1, 1700000, NULL, false, 0, NOW() - INTERVAL '4 days',  'tranthuha'),
        ('eb3bd5f1-0fba-455c-93ed-b88c70a2fcf4', bk_08, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      3000000, 1, 3000000, NULL, false, 0, NOW() - INTERVAL '3 days',  'tranthuha'),
        ('433a0cd3-f893-4be5-b97c-fb6b06a0df66', bk_09, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      1700000, 1, 1700000, NULL, false, 0, NOW() - INTERVAL '2 days',  'tranthuha'),
        ('d452641b-f851-4a27-baaa-8b6b60a64a1f', bk_09, 'MINIBAR',       'Nước ngọt & Snack phòng 201',  60000, 2,  120000, 'Khách dùng tối qua', false, 0, NOW() - INTERVAL '5 hours', 'tranthuha'),
        ('cf4c5f56-3c6a-4536-a873-483a49d5b5c3', bk_10, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      3000000, 1, 3000000, NULL, false, 0, NOW() - INTERVAL '2 days',  'tranthuha'),
        ('c140b055-50cd-4b3f-9bf1-6654ad3dd520', bk_11, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      2000000, 1, 2000000, NULL, false, 0, NOW() - INTERVAL '1 day',   'tranthuha'),
        ('a11d4b70-2664-460e-ba5d-094db12b44c0', bk_12, 'ROOM_CHARGE',   'Tiền phòng tiêu chuẩn',      3000000, 1, 3000000, NULL, false, 0, NOW() - INTERVAL '6 hours', 'tranthuha')
    ON CONFLICT (id) DO NOTHING;

    -- ========================================================================
    -- F. GIAO DỊCH THANH TOÁN (payments) -> Chuẩn mã VNP-/PAY-/DEP-/REF-
    -- ========================================================================
    INSERT INTO payments (id, booking_id, payment_code, amount, payment_type, payment_method, payment_status, note, is_deleted, version, created_at, created_by)
    VALUES
        -- Doanh thu 14 ngày gần nhất
        ('15e9df10-5fb1-4d65-a1a0-7823ec76d1e2', bk_01, 'VNP-14820101',  900000, 'DEPOSIT',    'VN_PAY', 'COMPLETED', 'Thanh toán tiền cọc qua VNPAY',       false, 0, NOW() - INTERVAL '13 days', 'tranthuha'),
        ('5d80fc5d-5db0-4887-bfaf-67c67d5564cb', bk_01, 'PAY-8A3F21C9', 2260000, 'SETTLEMENT', 'CASH',   'COMPLETED', 'Tất toán tiền phòng và minibar',       false, 0, NOW() - INTERVAL '11 days', 'tranthuha'),
        ('39ee2ca1-c846-43d8-81cd-df20722876d2', bk_02, 'VNP-14820102', 1680000, 'DEPOSIT',    'VN_PAY', 'COMPLETED', 'Thanh toán tiền cọc qua VNPAY',       false, 0, NOW() - INTERVAL '10 days', 'tranthuha'),
        ('931738ab-1dc1-42d9-a2fc-55b90e36af4b', bk_02, 'VNP-14820103', 4170000, 'SETTLEMENT', 'VN_PAY', 'COMPLETED', 'Tất toán tiền phòng và giặt ủi VNPAY', false, 0, NOW() - INTERVAL '8 days',  'tranthuha'),
        ('520b2815-5092-42b9-a08a-d75fac95f92f', bk_03, 'DEP-4B8C20F1',  510000, 'DEPOSIT',    'CASH',   'COMPLETED', 'Thu tiền cọc tại quầy lễ tân',         false, 0, NOW() - INTERVAL '8 days',  'tranthuha'),
        ('1bb9edd3-c7cb-4280-ac22-57704053c9d5', bk_03, 'PAY-3C9E14A2', 1190000, 'SETTLEMENT', 'CASH',   'COMPLETED', 'Tất toán khi trả phòng',               false, 0, NOW() - INTERVAL '6 days',  'tranthuha'),
        ('9a3f40a7-376c-42a0-abe9-b41716110ec6', bk_04, 'PAY-9F1B72D4', 1000000, 'SETTLEMENT', 'CASH',   'COMPLETED', 'Thanh toán đủ tiền phòng',             false, 0, NOW() - INTERVAL '5 days',  'tranthuha'),
        ('1b6b5114-4051-47fa-b14e-6d1cdf047a38', bk_05, 'VNP-14820105',  900000, 'DEPOSIT',    'VN_PAY', 'COMPLETED', 'Thanh toán tiền cọc qua VNPAY',       false, 0, NOW() - INTERVAL '5 days',  'tranthuha'),
        ('4c6c242e-bd8c-443c-91a0-0f765d81dfa5', bk_05, 'VNP-14820106', 2100000, 'SETTLEMENT', 'VN_PAY', 'COMPLETED', 'Tất toán trả phòng qua VNPAY',         false, 0, NOW() - INTERVAL '3 days',  'tranthuha'),
        ('18f352fa-c9db-4999-adec-6095e21a0b79', bk_06, 'VNP-14820107', 1680000, 'DEPOSIT',    'VN_PAY', 'COMPLETED', 'Cọc phòng Suite VIP qua VNPAY',        false, 0, NOW() - INTERVAL '4 days',  'tranthuha'),
        ('6e6d6f38-0646-40ea-914b-ad0f9dc2944d', bk_06, 'PAY-5D4A88E1', 4220000, 'SETTLEMENT', 'CASH',   'COMPLETED', 'Tất toán tiền phòng và trả phòng trễ', false, 0, NOW() - INTERVAL '2 days',  'tranthuha'),
        ('562fe29c-30ef-4122-bb7a-8a1436435bb0', bk_07, 'PAY-2E7C63B5', 1700000, 'SETTLEMENT', 'CASH',   'COMPLETED', 'Tất toán tiền mặt tại quầy',           false, 0, NOW() - INTERVAL '1 day',   'tranthuha'),
        -- Giao dịch TRONG CA HÔM NAY (hiển thị ngay trong Báo cáo Giao ca của admin)
        ('ed914134-2efd-4fcc-89d9-9bdfb37452b4', bk_08, 'VNP-14820108',  900000, 'DEPOSIT',    'VN_PAY', 'COMPLETED', 'Thanh toán tiền cọc qua VNPAY',       false, 0, NOW() - INTERVAL '2 days',  'tranthuha'),
        ('188e031f-4b71-48e2-adbb-9885d66f580a', bk_08, 'PAY-7B2D90F3', 2100000, 'SETTLEMENT', 'CASH',   'COMPLETED', 'Tất toán trả phòng sáng nay',          false, 0, NOW() - INTERVAL '2 hours', 'admin'),
        ('5ee3df92-71d6-4f62-bf26-21c25b3de4c1', bk_09, 'VNP-14820109',  510000, 'DEPOSIT',    'VN_PAY', 'COMPLETED', 'Cọc 30% phòng 201 qua VNPAY',          false, 0, NOW() - INTERVAL '1 day',   'tranthuha'),
        ('6283d338-f293-4936-887c-57caec79e5b4', bk_10, 'VNP-14820110',  900000, 'DEPOSIT',    'VN_PAY', 'COMPLETED', 'Thanh toán tiền cọc qua VNPAY',       false, 0, NOW() - INTERVAL '2 days',  'tranthuha'),
        ('81e26007-2715-4971-87d2-2acb7673170f', bk_10, 'VNP-14820111', 2100000, 'SETTLEMENT', 'VN_PAY', 'COMPLETED', 'Đã thanh toán đủ trước khi trả phòng', false, 0, NOW() - INTERVAL '3 hours', 'admin'),
        ('18e4cc03-9dde-410e-a310-ced9438caf5f', bk_11, 'VNP-14820112',  600000, 'DEPOSIT',    'VN_PAY', 'COMPLETED', 'Cọc VNPAY đơn gia đình 2 phòng',       false, 0, NOW() - INTERVAL '4 hours', 'admin'),
        ('c88b6829-c7f3-4e29-b7c9-c41f35032257', bk_12, 'DEP-6C1F48A9',  900000, 'DEPOSIT',    'CASH',   'COMPLETED', 'Thu tiền cọc tại quầy lễ tân',         false, 0, NOW() - INTERVAL '1 hour',  'admin'),
        -- Đơn hủy có hoàn tiền (test trừ doanh thu thuần)
        ('73d9e069-9982-4ced-9a13-342ec3478667', bk_13, 'DEP-1A9E54C7',  510000, 'DEPOSIT',    'CASH',   'COMPLETED', 'Thu tiền cọc ban đầu',                 false, 0, NOW() - INTERVAL '3 days',  'tranthuha'),
        ('2471f610-30c0-4940-bad7-c8affa917fd4', bk_13, 'REF-9D4B31E2',  510000, 'REFUND',     'CASH',   'COMPLETED', 'Hoàn cọc do khách hủy đúng quy định',  false, 0, NOW() - INTERVAL '1 day',   'admin')
    ON CONFLICT (payment_code) DO NOTHING;

    -- ========================================================================
    -- G. CẬP NHẬT TRẠNG THÁI PHÒNG & TASK BUỒNG PHÒNG (housekeeping_tasks)
    -- ========================================================================
    IF v_r201 IS NOT NULL THEN UPDATE rooms SET status = 'OCCUPIED',     updated_at = NOW() WHERE id = v_r201; END IF;
    IF v_r301 IS NOT NULL THEN UPDATE rooms SET status = 'OCCUPIED',     updated_at = NOW() WHERE id = v_r301; END IF;
    IF v_r404 IS NOT NULL THEN UPDATE rooms SET status = 'MAINTENANCE',  updated_at = NOW() WHERE id = v_r404; END IF;

    -- Khôi phục phiếu demo còn dang dở nếu phòng cũ đã bị xóa hoặc tạo lại.
    -- Chỉ đổi trạng thái phòng khi phiếu demo được tạo hoặc khôi phục thành công.
    WITH demo_tasks (id, room_id, priority, status, notes, started_at, created_at) AS (
        VALUES
            ('137ab1c8-16cf-4fe6-8f57-d8ecf73a1b36', v_r104, 'HIGH', 'PENDING',
             'Khách vừa trả phòng, cần dọn gấp cho đoàn chiều nay', NULL, NOW() - INTERVAL '40 minutes'),
            ('2ef8c16f-d1fe-49ac-a245-a8c8638fb6be', v_r304, 'URGENT', 'IN_PROGRESS',
             'Đang thay ga giường và kiểm kê minibar', NOW() - INTERVAL '20 minutes', NOW() - INTERVAL '1 hour')
    ), eligible_rooms AS (
        SELECT r.id
        FROM rooms r
        WHERE r.id IN (v_r104, v_r304)
          AND NOT r.is_deleted AND r.is_active
          AND r.status IN ('VACANT_CLEAN', 'VACANT_DIRTY')
          AND NOT EXISTS (
              SELECT 1 FROM housekeeping_tasks other
              WHERE other.room_id = r.id AND NOT other.is_deleted
                AND other.task_status IN ('PENDING', 'IN_PROGRESS')
          )
          AND NOT EXISTS (
              SELECT 1 FROM booking_items bi JOIN bookings b ON b.id = bi.booking_id
              WHERE bi.room_id = r.id AND NOT bi.is_deleted AND NOT b.is_deleted
                AND b.status = 'CHECKED_IN'
          )
        ORDER BY r.id
        FOR UPDATE
    ), seeded AS (
        INSERT INTO housekeeping_tasks AS existing
            (id, room_id, task_type, task_priority, task_status, assigned_staff_id,
             notes, start_time, is_deleted, version, created_at, created_by)
        SELECT demo.id, demo.room_id, 'CHECKOUT_CLEAN', demo.priority, demo.status, staff.id,
               demo.notes, demo.started_at, false, 0, demo.created_at, 'tranthuha'
        FROM demo_tasks demo
        JOIN eligible_rooms room ON room.id = demo.room_id
        JOIN users staff ON staff.username = 'lequanghuy' AND NOT staff.is_deleted AND staff.status = 'ACTIVE'
        ON CONFLICT (id) DO UPDATE SET
            room_id = EXCLUDED.room_id,
            assigned_staff_id = EXCLUDED.assigned_staff_id,
            task_status = EXCLUDED.task_status,
            start_time = EXCLUDED.start_time,
            updated_at = NOW(),
            version = existing.version + 1
        WHERE NOT existing.is_deleted
          AND existing.task_type = 'CHECKOUT_CLEAN'
          AND existing.task_status IN ('PENDING', 'IN_PROGRESS')
          AND NOT EXISTS (SELECT 1 FROM rooms original WHERE original.id = existing.room_id AND NOT original.is_deleted)
        RETURNING room_id, task_status
    )
    UPDATE rooms r
    SET status = CASE WHEN seeded.task_status = 'IN_PROGRESS' THEN 'CLEANING' ELSE 'VACANT_DIRTY' END,
        updated_at = NOW(),
        version = r.version + 1
    FROM seeded
    WHERE r.id = seeded.room_id;

    RAISE NOTICE '>>> BƠM DỮ LIỆU MẪU CHUẨN UUID THÀNH CÔNG! (4 nhân viên, 8 khách, 14 đơn đặt phòng, 21 giao dịch, 2 task buồng phòng)';
END $$;
