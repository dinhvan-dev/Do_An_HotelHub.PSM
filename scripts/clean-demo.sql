-- ============================================================================
-- HOTELHUB PMS - SCRIPT DỌN SẠCH DỮ LIỆU MẪU (GIỮ NGUYÊN DỮ LIỆU THẬT)
-- ============================================================================
-- Xóa sạch toàn bộ dữ liệu mẫu được bơm từ seed-demo.sql (cả bản UUID mới lẫn bản demo-* cũ),
-- tuyệt đối không ảnh hưởng tới tài khoản/đơn đặt phòng thật của bạn.
--
-- Cách chạy bằng PowerShell:
--   $env:PGPASSWORD="123456"
--   & "C:\Program Files\PostgreSQL\18\bin\psql.exe" -h 127.0.0.1 -p 5432 -U postgres -d hotelhub -f "D:\Do_An\HotelHub\scripts\clean-demo.sql"
-- Hoặc mở file này trong pgAdmin 4 -> chọn database "hotelhub" -> Query Tool -> bấm Execute (F5).
-- ============================================================================

SET client_encoding = 'UTF8';

BEGIN;

-- 1. Xóa các bản ghi dữ liệu mẫu theo đúng thứ tự khóa ngoại (gồm cả bản UUID mới & bản demo-* cũ)
DELETE FROM housekeeping_tasks
WHERE id LIKE 'demo-%'
   OR id IN (
       '137ab1c8-16cf-4fe6-8f57-d8ecf73a1b36',
       '2ef8c16f-d1fe-49ac-a245-a8c8638fb6be'
   )
   OR assigned_staff_id IN (
       'a5fb6e0c-0515-482f-b621-c4cb7aca9477',
       '582747e7-ac0a-4290-a2f3-6e1e3c7d81d8',
       '7dbbc679-de66-4a36-af90-d75a87a0d3a2',
       '5e8461b6-d175-4fb6-aa6e-b5cf52c62fd1'
   );

DELETE FROM payments
WHERE id LIKE 'demo-%'
   OR booking_id IN (
       '12440891-e8f7-4b9f-949f-5c610f8930d0', 'eeab3a6b-ca04-4598-8caa-1d03551739a3',
       '5bbd0a97-e5d7-4ea8-a55a-105ba3d376f5', '4f40ef3a-c18b-4713-9d14-e607e626668e',
       'c4f25575-82b5-408a-a214-e34d6a8678ed', '5e6b159b-214d-41ad-a310-b1e7adc861ee',
       '12f93023-4727-4caf-9265-3134e3e08b46', 'cf394c2a-651e-485d-a807-e4ebc0023131',
       '535f2c04-5de0-4560-bd7d-1c980016cd0e', '2309c29f-1ea6-4d9b-92fe-da5a582079d2',
       '90be4fb4-5859-4ad4-ac62-58206d50a09a', '2f5d0f89-6d5a-46aa-b320-43b69b3e29a4',
       '1582f9ef-d0bf-484f-957c-5c2919361f85', '9eead8ea-728e-46c9-a8fa-087ede2b5118'
   );

DELETE FROM booking_charges
WHERE id LIKE 'demo-%'
   OR booking_id IN (
       '12440891-e8f7-4b9f-949f-5c610f8930d0', 'eeab3a6b-ca04-4598-8caa-1d03551739a3',
       '5bbd0a97-e5d7-4ea8-a55a-105ba3d376f5', '4f40ef3a-c18b-4713-9d14-e607e626668e',
       'c4f25575-82b5-408a-a214-e34d6a8678ed', '5e6b159b-214d-41ad-a310-b1e7adc861ee',
       '12f93023-4727-4caf-9265-3134e3e08b46', 'cf394c2a-651e-485d-a807-e4ebc0023131',
       '535f2c04-5de0-4560-bd7d-1c980016cd0e', '2309c29f-1ea6-4d9b-92fe-da5a582079d2',
       '90be4fb4-5859-4ad4-ac62-58206d50a09a', '2f5d0f89-6d5a-46aa-b320-43b69b3e29a4',
       '1582f9ef-d0bf-484f-957c-5c2919361f85', '9eead8ea-728e-46c9-a8fa-087ede2b5118'
   );

DELETE FROM booking_items
WHERE id LIKE 'demo-%'
   OR booking_id IN (
       '12440891-e8f7-4b9f-949f-5c610f8930d0', 'eeab3a6b-ca04-4598-8caa-1d03551739a3',
       '5bbd0a97-e5d7-4ea8-a55a-105ba3d376f5', '4f40ef3a-c18b-4713-9d14-e607e626668e',
       'c4f25575-82b5-408a-a214-e34d6a8678ed', '5e6b159b-214d-41ad-a310-b1e7adc861ee',
       '12f93023-4727-4caf-9265-3134e3e08b46', 'cf394c2a-651e-485d-a807-e4ebc0023131',
       '535f2c04-5de0-4560-bd7d-1c980016cd0e', '2309c29f-1ea6-4d9b-92fe-da5a582079d2',
       '90be4fb4-5859-4ad4-ac62-58206d50a09a', '2f5d0f89-6d5a-46aa-b320-43b69b3e29a4',
       '1582f9ef-d0bf-484f-957c-5c2919361f85', '9eead8ea-728e-46c9-a8fa-087ede2b5118'
   );

DELETE FROM bookings
WHERE id LIKE 'demo-%'
   OR id IN (
       '12440891-e8f7-4b9f-949f-5c610f8930d0', 'eeab3a6b-ca04-4598-8caa-1d03551739a3',
       '5bbd0a97-e5d7-4ea8-a55a-105ba3d376f5', '4f40ef3a-c18b-4713-9d14-e607e626668e',
       'c4f25575-82b5-408a-a214-e34d6a8678ed', '5e6b159b-214d-41ad-a310-b1e7adc861ee',
       '12f93023-4727-4caf-9265-3134e3e08b46', 'cf394c2a-651e-485d-a807-e4ebc0023131',
       '535f2c04-5de0-4560-bd7d-1c980016cd0e', '2309c29f-1ea6-4d9b-92fe-da5a582079d2',
       '90be4fb4-5859-4ad4-ac62-58206d50a09a', '2f5d0f89-6d5a-46aa-b320-43b69b3e29a4',
       '1582f9ef-d0bf-484f-957c-5c2919361f85', '9eead8ea-728e-46c9-a8fa-087ede2b5118'
   );

DELETE FROM guests
WHERE id LIKE 'demo-%'
   OR id IN (
       'f7848135-5351-43d7-8b83-fde4b25b2f12', '26640975-3618-4f2b-96b9-6e287f7cd9aa',
       '7c8f8c18-ce18-4f1d-bec8-971e88db47aa', '4190b401-61fd-417b-818d-8670a6ba2b46',
       '67b8a814-906f-4801-8f54-f7d90ee74257', 'f66fa996-c8b8-4acc-a4da-e6706001895a',
       '66d5ec2c-93ba-472a-b423-e3148f4fdcfc', '27343e8b-fa29-4d1c-8d18-fb97ab54e9c9'
   );

DELETE FROM user_roles
WHERE user_id IN (
    SELECT id FROM users
    WHERE username IN (
        'manager_demo', 'receptionist_demo', 'housekeeper_demo', 'accountant_demo',
        'nguyenmanh', 'tranthuha', 'lequanghuy', 'phamngoclinh'
    )
);

DELETE FROM users
WHERE username IN (
    'manager_demo', 'receptionist_demo', 'housekeeper_demo', 'accountant_demo',
    'nguyenmanh', 'tranthuha', 'lequanghuy', 'phamngoclinh'
);

-- 2. Khôi phục 5 phòng mẫu về trạng thái trống sạch (nếu không thuộc đơn thật nào đang ở)
UPDATE rooms
SET status = 'VACANT_CLEAN', updated_at = NOW()
WHERE room_number IN ('104', '201', '301', '304', '404')
  AND is_deleted = false
  AND id NOT IN (
      SELECT bi.room_id
      FROM booking_items bi
      JOIN bookings b ON b.id = bi.booking_id
      WHERE bi.room_id IS NOT NULL
        AND bi.is_deleted = false
        AND b.is_deleted = false
        AND b.status = 'CHECKED_IN'
  );

COMMIT;
