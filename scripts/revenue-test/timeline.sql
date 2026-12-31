-- Input is the plan, with relative dates. Only move timestamps and dates.
BEGIN;
SET LOCAL TIME ZONE 'Asia/Ho_Chi_Minh';
CREATE TEMP TABLE plan ON COMMIT DROP AS
SELECT id, tasks, current_date + created AS booked, current_date + start AS scheduled,
       current_date + finish AS planned_out, current_date + arrival AS arrived,
       current_date + departure AS departed, current_date + service_day AS service_date
FROM jsonb_to_recordset($data$__PLAN__$data$::jsonb)
     AS x(id text, tasks jsonb, created int, start int, finish int, arrival int, departure int, service_day int);
DO $$
BEGIN
    IF current_database() !~ '^hh_revenue_[0-9a-f]{12}$'
        OR (SELECT count(*) FROM plan JOIN bookings USING (id)) <> 150 THEN
        RAISE EXCEPTION 'Invalid test database or booking set';
    END IF;
END $$;

UPDATE bookings b SET check_in_date=scheduled, check_out_date=planned_out,
    actual_check_in_date=CASE WHEN actual_check_in_date IS NOT NULL THEN arrived END,
    actual_check_out_date=CASE WHEN actual_check_out_date IS NOT NULL THEN departed END,
    created_at=booked + time '07:00',
    cancelled_at=CASE WHEN status='CANCELLED' THEN booked + 1 + time '08:15'
                      WHEN status='NO_SHOW' THEN scheduled + time '18:00' END,
    expected_check_in_time=time '14:00',
    updated_at=CASE status WHEN 'CHECKED_OUT' THEN departed + time '11:00'
                           WHEN 'CHECKED_IN' THEN arrived + time '14:00'
                           WHEN 'NO_SHOW' THEN scheduled + time '18:00'
                           WHEN 'CANCELLED' THEN booked + 1 + time '08:15'
                           ELSE booked + time '07:01' END
FROM plan WHERE b.id=plan.id;

UPDATE booking_items i SET created_at=b.created_at, updated_at=b.updated_at
FROM bookings b WHERE b.id=i.booking_id;
UPDATE booking_charges c SET created_at=CASE WHEN charge_type='ROOM_CHARGE' THEN booked + time '07:01'
    ELSE service_date + time '09:15' END FROM plan WHERE c.booking_id=plan.id;
UPDATE payments p SET created_at=CASE payment_type
    WHEN 'REFUND' THEN booked + 1 + time '08:15'
    WHEN 'SETTLEMENT' THEN departed + time '10:45'
    ELSE booked + time '07:01' END
FROM plan WHERE p.booking_id=plan.id;
UPDATE wallet_transactions w SET created_at=p.created_at
FROM payments p WHERE w.transaction_code=p.payment_code;

UPDATE housekeeping_tasks h SET created_at=departed + time '11:00',
    start_time=departed + time '11:10', completed_time=departed + time '11:40',
    updated_at=departed + time '11:40'
FROM plan WHERE plan.tasks ? h.id;
UPDATE housekeeping_tasks h SET created_at=departed + time '10:40',
    completed_time=departed + time '10:40', minibar_posted_at=departed + time '10:40',
    updated_at=departed + time '10:40'
FROM plan WHERE h.booking_id=plan.id AND task_type='MINIBAR_CHECK';
COMMIT;
