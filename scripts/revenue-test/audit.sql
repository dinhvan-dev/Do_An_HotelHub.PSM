-- This audit reads actual records independently of Spring and the Python plan.
BEGIN READ ONLY;
SET LOCAL TIME ZONE 'Asia/Ho_Chi_Minh';
WITH stays AS (
    SELECT b.id, b.guest_id, b.status, i.room_id, i.nightly_rate, d::date AS night
    FROM bookings b JOIN booking_items i ON b.id=i.booking_id
    CROSS JOIN LATERAL generate_series(
        greatest(b.check_in_date, b.actual_check_in_date),
        least(current_date, b.check_out_date - 1, b.actual_check_out_date - 1),
        interval '1 day') d
    WHERE b.status IN ('CHECKED_IN','CHECKED_OUT') AND NOT b.is_deleted AND NOT i.is_deleted
), collisions AS (
    SELECT i.room_id, d FROM bookings b JOIN booking_items i ON b.id=i.booking_id
    CROSS JOIN LATERAL generate_series(b.check_in_date,b.check_out_date-1,interval '1 day') d
    WHERE b.status IN ('CHECKED_IN','CHECKED_OUT','PENDING','CONFIRMED')
    GROUP BY 1,2 HAVING count(*) > 1
), receipts AS (
    SELECT booking_id, sum(CASE WHEN payment_type='REFUND' THEN -amount ELSE amount END) AS paid
    FROM payments WHERE payment_status='COMPLETED' AND NOT is_deleted GROUP BY 1
), bills AS (
    SELECT booking_id,sum(amount) AS billed FROM booking_charges WHERE NOT is_deleted GROUP BY 1
), wallets AS (
    SELECT wallet_id,sum(CASE WHEN type='BOOKING_PAYMENT' THEN -amount ELSE amount END) AS balance
    FROM wallet_transactions WHERE status='COMPLETED' GROUP BY 1
)
SELECT json_build_object(
    'guests',(SELECT count(DISTINCT g.user_id) FROM guests g JOIN user_roles u ON u.user_id=g.user_id WHERE role='GUEST'),
    'completedGuests',(SELECT count(DISTINCT guest_id) FROM bookings WHERE status='CHECKED_OUT'),
    'bookings',(SELECT count(*) FROM bookings),
    'rooms',(SELECT count(*) FROM rooms WHERE is_active AND NOT is_deleted),
    'days',(SELECT count(DISTINCT night) FROM stays),
    'nights',(SELECT count(*) FROM stays),
    'roomRevenue',(SELECT sum(nightly_rate) FROM stays),
    'extras',(SELECT sum(c.amount) FROM booking_charges c JOIN bookings b ON b.id=c.booking_id
              WHERE b.status IN ('CHECKED_IN','CHECKED_OUT') AND c.charge_type!='ROOM_CHARGE'),
    'payments',(SELECT count(*) FROM payments WHERE payment_status='COMPLETED'),
    'netPayments',(SELECT sum(paid) FROM receipts),
    'refunds',(SELECT count(*) FROM payments WHERE payment_type='REFUND'),
    'cleanings',(SELECT count(*) FROM housekeeping_tasks WHERE task_type='CHECKOUT_CLEAN' AND task_status='COMPLETED'),
    'overlaps',(SELECT count(*) FROM collisions),
    'unsettled',(SELECT count(*) FROM bookings b LEFT JOIN bills x ON x.booking_id=b.id
                 LEFT JOIN receipts p ON p.booking_id=b.id WHERE b.status='CHECKED_OUT'
                 AND (x.billed IS NULL OR x.billed IS DISTINCT FROM p.paid)),
    'walletErrors',(SELECT count(*) FROM guest_wallets g LEFT JOIN wallets w ON g.id=w.wallet_id
                    WHERE g.balance IS DISTINCT FROM w.balance)
);
COMMIT;
