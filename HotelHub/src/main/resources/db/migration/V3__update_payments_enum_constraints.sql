-- Đồng bộ ràng buộc CHECK của bảng payments để chấp nhận WALLET và FULL_PAYMENT
ALTER TABLE payments
    DROP CONSTRAINT IF EXISTS payments_payment_method_check;
ALTER TABLE payments
    ADD CONSTRAINT payments_payment_method_check
        CHECK (payment_method IN ('VN_PAY', 'WALLET', 'CASH'));

ALTER TABLE payments
    DROP CONSTRAINT IF EXISTS payments_payment_type_check;
ALTER TABLE payments
    ADD CONSTRAINT payments_payment_type_check
        CHECK (payment_type IN ('DEPOSIT', 'FULL_PAYMENT', 'SETTLEMENT', 'REFUND', 'ADDITIONAL'));
