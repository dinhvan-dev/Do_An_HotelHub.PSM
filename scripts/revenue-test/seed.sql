\getenv fixture_hash HH_HASH
BEGIN;
SET LOCAL TIME ZONE 'Asia/Ho_Chi_Minh';
DO $$
BEGIN
    IF current_database() !~ '^hh_revenue_[0-9a-f]{12}$'
        OR EXISTS (SELECT FROM bookings) OR (SELECT count(*) FROM users) <> 1
        OR (SELECT count(*) FROM rooms) <> 16 THEN
        RAISE EXCEPTION 'Expected fresh HotelHub test catalog';
    END IF;
END $$;

-- Expand the default 16 rooms to 42 without copying any live customer data.
WITH catalog AS (
    SELECT *, row_number() OVER (ORDER BY room_number) AS n FROM rooms
)
INSERT INTO rooms(id, room_number, floor, room_type_id, resort_zone_id, status,
                  is_active, created_at, created_by, version, is_deleted)
SELECT gen_random_uuid(), 'T' || i, floor, room_type_id, resort_zone_id, 'VACANT_CLEAN',
       true, current_date - 90, 'revenue-test', 0, false
FROM generate_series(1,26) i JOIN catalog ON n = (i - 1) % 16 + 1;

CREATE TEMP TABLE actors ON COMMIT DROP AS
SELECT gen_random_uuid()::text id, 'rev' || lpad(i::text,3,'0') username,
       '0988000' || lpad(i::text,3,'0') phone, 'Khách thử ' || i label,
       'GUEST' role FROM generate_series(1,100) i
UNION ALL SELECT gen_random_uuid()::text, username, phone, label, role FROM (VALUES
 ('rev_desk','0988000101','Lễ tân thử','RECEPTIONIST'),
 ('rev_hk','0988000102','Buồng phòng thử','HOUSEKEEPER'),
 ('rev_acc','0988000103','Kế toán thử','ACCOUNTANT')) s(username,phone,label,role);

INSERT INTO users(id, username, full_name, email, phone_number, password, status, created_at,
                  created_by, version, is_deleted)
SELECT id, username, label, username || '@example.test', phone, :'fixture_hash',
       'ACTIVE', current_date - 70, 'revenue-test', 0, false FROM actors;
INSERT INTO user_roles(user_id, role) SELECT id, role FROM actors;
INSERT INTO guests(id,user_id,full_name,phone_number,email,id_type,id_number,nationality,
                   status,is_vip,total_stays,created_at,created_by,version,is_deleted)
SELECT gen_random_uuid(),id,label,phone,username || '@example.test','PASSPORT','TEST' || username,
       'Việt Nam','ACTIVE',false,0,current_date - 70,'revenue-test',0,false
FROM actors WHERE role='GUEST';
INSERT INTO guest_wallets(id,guest_id,user_id,balance,created_at,created_by,version,is_deleted)
SELECT gen_random_uuid(),id,user_id,50000000,current_date - 65,'revenue-test',0,false FROM guests;
INSERT INTO wallet_transactions(id,wallet_id,guest_id,user_id,transaction_code,type,status,
        amount,balance_before,balance_after,reference_code,description,created_at,created_by,version,is_deleted)
SELECT gen_random_uuid(),w.id,w.guest_id,w.user_id,'WT-' || username,'TOP_UP','COMPLETED',
       balance,0,balance,'TEST-' || username,'Số dư thử',w.created_at,'revenue-test',0,false
FROM guest_wallets w JOIN actors a ON w.user_id=a.id;
COMMIT;
