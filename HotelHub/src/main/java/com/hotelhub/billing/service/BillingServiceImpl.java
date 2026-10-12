package com.hotelhub.billing.service;

import com.hotelhub.billing.domain.BookingCharge;
import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.dto.request.AddChargeRequest;
import com.hotelhub.billing.dto.request.PaymentCreateRequest;
import com.hotelhub.billing.dto.response.BillSummaryResponse;
import com.hotelhub.billing.dto.response.ChargeResponse;
import com.hotelhub.billing.dto.response.PaymentResponse;
import com.hotelhub.billing.enums.ChargeType;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.exception.BillingErrorCode;
import com.hotelhub.billing.mapper.BillingMapper;
import com.hotelhub.billing.repository.BookingChargeRepository;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BillingServiceImpl implements BillingService {

    private final BillingMapper billingMapper;
    private final BookingRepository bookingRepository;
    private final BookingChargeRepository bookingChargeRepository;
    private final PaymentRepository paymentRepository;

    @Override
    @Transactional
    public void initializeBookingBilling(Booking booking) {
        log.info("[BillingService] Khởi tạo hóa đơn và tiền cọc cho đơn: {}", booking.getBookingCode());
        ensureRoomChargeAndDeposit(booking);
    }

    @Override
    @Transactional
    public ChargeResponse addCharge(AddChargeRequest request) {
        log.info("[BillingService] Thêm phụ phí cho đơn booking: {}, Loại: {}", request.getBookingCode(), request.getChargeType());

        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        if (booking.getStatus() == BookingStatus.CHECKED_OUT || booking.getStatus() == BookingStatus.CANCELLED) {
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING);
        }

        // Đảm bảo tiền phòng gốc đã được ghi nhận vào hóa đơn
        ensureRoomChargeAndDeposit(booking);

        // Quy tắc Lễ tân: Nếu hóa đơn đã được thanh toán đủ (tất toán xong), không được phép thêm phụ phí
        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(booking.getId());
        BigDecimal totalPaid = paymentRepository.sumPaidAmountByBookingId(booking.getId());
        if (totalCharges.compareTo(BigDecimal.ZERO) > 0 && totalPaid.compareTo(totalCharges) >= 0) {
            log.warn("[BillingService] Đơn {} đã tất toán hoàn tất, từ chối thêm phụ phí!", booking.getBookingCode());
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_SETTLED_BOOKING);
        }

        int quantity = (request.getQuantity() != null && request.getQuantity() > 0) ? request.getQuantity() : 1;
        BigDecimal unitPrice = request.getUnitPrice() != null ? request.getUnitPrice() : BigDecimal.ZERO;
        BigDecimal amount = unitPrice.multiply(BigDecimal.valueOf(quantity));

        BookingCharge charge = new BookingCharge();
        charge.setBookingId(booking.getId());
        charge.setChargeType(request.getChargeType());
        charge.setDescription(request.getDescription());
        charge.setUnitPrice(unitPrice);
        charge.setQuantity(quantity);
        charge.setAmount(amount);

        BookingCharge savedCharge = bookingChargeRepository.save(charge);
        return billingMapper.toChargeResponse(savedCharge);
    }

    @Override
    @Transactional
    public PaymentResponse processPayment(PaymentCreateRequest request) {
        log.info("[BillingService] Thực hiện thanh toán cho đơn: {}, Số tiền: {}", request.getBookingCode(), request.getAmount());

        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING);
        }

        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID);
        }

        ensureRoomChargeAndDeposit(booking);

        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(booking.getId());
        BigDecimal totalPaid = paymentRepository.sumPaidAmountByBookingId(booking.getId());
        BigDecimal balance = totalCharges.subtract(totalPaid);

        if (balance.compareTo(BigDecimal.ZERO) <= 0) {
            log.warn("[BillingService] Đơn {} đã tất toán xong, không còn dư nợ!", booking.getBookingCode());
            throw new BusinessException(BillingErrorCode.BILL_ALREADY_SETTLED);
        }

        String paymentCode = "PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        PaymentType type = request.getPaymentType() != null ? request.getPaymentType() : PaymentType.SETTLEMENT;

        Payment payment = new Payment();
        payment.setBookingId(booking.getId());
        payment.setPaymentCode(paymentCode);
        payment.setAmount(request.getAmount());
        payment.setPaymentMethod(request.getPaymentMethod());
        payment.setPaymentType(type);
        payment.setPaymentStatus(PaymentStatus.COMPLETED);
        payment.setNote(request.getNote());

        Payment savedPayment = paymentRepository.save(payment);
        return billingMapper.toPaymentResponse(savedPayment);
    }

    @Override
    public BillSummaryResponse getBillSummary(String bookingCode) {
        log.info("[BillingService] Lấy bảng kê hóa đơn cho đơn: {}", bookingCode);

        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(bookingCode)
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        String bookingId = booking.getId();
        ensureRoomChargeAndDeposit(booking);

        List<BookingCharge> charges = bookingChargeRepository.findByBookingIdAndDeletedFalse(bookingId);
        List<Payment> payments = paymentRepository.findByBookingIdAndDeletedFalse(bookingId);

        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(bookingId);
        BigDecimal totalPaid = paymentRepository.sumPaidAmountByBookingId(bookingId);
        BigDecimal balance = totalCharges.subtract(totalPaid);
        boolean settled = totalCharges.compareTo(BigDecimal.ZERO) > 0 && balance.compareTo(BigDecimal.ZERO) <= 0;

        List<ChargeResponse> chargeResponses = charges.stream()
                .map(billingMapper::toChargeResponse)
                .toList();

        List<PaymentResponse> paymentResponses = payments.stream()
                .map(billingMapper::toPaymentResponse)
                .toList();

        return BillSummaryResponse.builder()
                .bookingCode(booking.getBookingCode())
                .guestName(null)
                .roomNumber(null)
                .roomTypeName(null)
                .charges(chargeResponses)
                .payments(paymentResponses)
                .totalCharges(totalCharges)
                .totalPaid(totalPaid)
                .balance(balance)
                .settled(settled)
                .build();
    }

    @Override
    public boolean isBookingSettled(String bookingId) {
        Booking booking = bookingRepository.findByIdAndDeletedFalse(bookingId)
                .orElse(null);
        if (booking == null) {
            return false;
        }

        ensureRoomChargeAndDeposit(booking);

        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(bookingId);
        BigDecimal totalPaid = paymentRepository.sumPaidAmountByBookingId(bookingId);

        // Hóa đơn được coi là đã tất toán khi tổng tiền phát sinh > 0 và số tiền đã thanh toán >= tổng tiền
        return totalCharges.compareTo(BigDecimal.ZERO) > 0 && totalPaid.compareTo(totalCharges) >= 0;
    }

    /**
     * Đồng bộ đảm bảo Tiền phòng gốc và Tiền cọc luôn hiện diện trong sổ phụ hóa đơn (Billing Ledger).
     */
    private void ensureRoomChargeAndDeposit(Booking booking) {
        String bookingId = booking.getId();

        // 1. Đồng bộ Tiền phòng (ROOM_CHARGE)
        List<BookingCharge> existingRoomCharges = bookingChargeRepository
                .findByBookingIdAndChargeTypeAndDeletedFalse(bookingId, ChargeType.ROOM_CHARGE);
        if (existingRoomCharges.isEmpty() && booking.getTotalAmount() != null && booking.getTotalAmount().compareTo(BigDecimal.ZERO) > 0) {
            BookingCharge roomCharge = new BookingCharge();
            roomCharge.setBookingId(bookingId);
            roomCharge.setChargeType(ChargeType.ROOM_CHARGE);
            roomCharge.setDescription("Tiền phòng tiêu chuẩn");
            roomCharge.setUnitPrice(booking.getTotalAmount());
            roomCharge.setQuantity(1);
            roomCharge.setAmount(booking.getTotalAmount());
            bookingChargeRepository.save(roomCharge);
        }

        // 2. Đồng bộ Tiền đặt cọc (DEPOSIT)
        if (booking.getDepositAmount() != null && booking.getDepositAmount().compareTo(BigDecimal.ZERO) > 0) {
            List<Payment> existingPayments = paymentRepository.findByBookingIdAndDeletedFalse(bookingId);
            boolean hasDeposit = existingPayments.stream().anyMatch(p -> p.getPaymentType() == PaymentType.DEPOSIT);
            if (!hasDeposit) {
                Payment deposit = new Payment();
                deposit.setBookingId(bookingId);
                deposit.setPaymentCode("DEP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                deposit.setAmount(booking.getDepositAmount());
                deposit.setPaymentMethod(PaymentMethod.CASH);
                deposit.setPaymentType(PaymentType.DEPOSIT);
                deposit.setPaymentStatus(PaymentStatus.COMPLETED);
                deposit.setNote("Tiền cọc khi tạo đơn đặt phòng " + booking.getBookingCode());
                paymentRepository.save(deposit);
            }
        }
    }
}
